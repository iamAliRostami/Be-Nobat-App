using System.Net;
using System.Net.Http.Headers;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using BeNobat.Web.Domain;
using BeNobat.Web.Infrastructure;
using Microsoft.EntityFrameworkCore;

namespace BeNobat.Web.Application;

public sealed class WebPushService(
    IDbContextFactory<AppDbContext> dbFactory,
    IHttpClientFactory httpClientFactory,
    IConfiguration configuration,
    ILogger<WebPushService> logger)
{
    public static bool IsSupportedEndpoint(string? endpoint) =>
        endpoint is { Length: > 0 and <= 2000 } &&
        Uri.TryCreate(endpoint, UriKind.Absolute, out var uri) &&
        uri.Scheme == Uri.UriSchemeHttps && uri.IsDefaultPort &&
        uri.UserInfo.Length == 0 && uri.Fragment.Length == 0 &&
        (uri.IdnHost is "fcm.googleapis.com" or "updates.push.services.mozilla.com" ||
         uri.IdnHost.EndsWith(".push.apple.com", StringComparison.Ordinal) ||
         uri.IdnHost.EndsWith(".notify.windows.com", StringComparison.Ordinal));

    private readonly SemaphoreSlim _vapidLock = new(1, 1);
    private string? _cachedPublicKey;
    private string? _cachedPrivateKey;

    public async Task<(string PublicKey, string PrivateKey)> GetOrCreateVapidKeysAsync(CancellationToken ct = default)
    {
        if (!string.IsNullOrEmpty(_cachedPublicKey) && !string.IsNullOrEmpty(_cachedPrivateKey))
        {
            return (_cachedPublicKey, _cachedPrivateKey);
        }

        var cfgPublic = configuration["WebPush:PublicKey"];
        var cfgPrivate = configuration["WebPush:PrivateKey"];
        if (!string.IsNullOrWhiteSpace(cfgPublic) && !string.IsNullOrWhiteSpace(cfgPrivate))
        {
            _cachedPublicKey = cfgPublic.Trim();
            _cachedPrivateKey = cfgPrivate.Trim();
            return (_cachedPublicKey, _cachedPrivateKey);
        }

        await _vapidLock.WaitAsync(ct);
        try
        {
            if (!string.IsNullOrEmpty(_cachedPublicKey) && !string.IsNullOrEmpty(_cachedPrivateKey))
            {
                return (_cachedPublicKey, _cachedPrivateKey);
            }

            await using var db = await dbFactory.CreateDbContextAsync(ct);
            var existing = await db.WebPushVapidKeys.AsNoTracking().FirstOrDefaultAsync(x => x.Id == 1, ct);
            if (existing is not null && !string.IsNullOrWhiteSpace(existing.PublicKey) && !string.IsNullOrWhiteSpace(existing.PrivateKey))
            {
                _cachedPublicKey = existing.PublicKey;
                _cachedPrivateKey = existing.PrivateKey;
                return (_cachedPublicKey, _cachedPrivateKey);
            }

            using var ecdsa = ECDsa.Create(ECCurve.NamedCurves.nistP256);
            var p = ecdsa.ExportParameters(includePrivateParameters: true);
            var uncompressedPublic = new byte[65];
            uncompressedPublic[0] = 0x04;
            Buffer.BlockCopy(p.Q.X!, 0, uncompressedPublic, 1, 32);
            Buffer.BlockCopy(p.Q.Y!, 0, uncompressedPublic, 33, 32);

            var pubB64 = Base64UrlEncode(uncompressedPublic);
            var privB64 = Base64UrlEncode(p.D!);

            await db.Database.ExecuteSqlInterpolatedAsync($"""
                INSERT INTO benobat."WebPushVapidKeys" ("Id", "PublicKey", "PrivateKey", "CreatedAtUtc")
                VALUES (1, {pubB64}, {privB64}, {DateTimeOffset.UtcNow})
                ON CONFLICT ("Id") DO NOTHING
                """, ct);
            var stored = await db.WebPushVapidKeys.AsNoTracking().SingleAsync(x => x.Id == 1, ct);
            _cachedPublicKey = stored.PublicKey;
            _cachedPrivateKey = stored.PrivateKey;
            return (_cachedPublicKey, _cachedPrivateKey);
        }
        finally
        {
            _vapidLock.Release();
        }
    }

    public async Task UpsertSubscriptionAsync(
        string userId,
        string endpoint,
        string p256dh,
        string auth,
        string? userAgent,
        CancellationToken ct = default)
    {
        await using var db = await dbFactory.CreateDbContextAsync(ct);
        var now = DateTimeOffset.UtcNow;
        await db.Database.ExecuteSqlInterpolatedAsync($"""
            INSERT INTO benobat."WebPushSubscriptions"
                ("Id", "CreatedAt", "UpdatedAt", "UserId", "Endpoint", "P256dh", "Auth", "UserAgent")
            VALUES ({Guid.NewGuid()}, {now}, {now}, {userId}, {endpoint}, {p256dh}, {auth}, {userAgent})
            ON CONFLICT ("Endpoint") DO UPDATE SET
                "UpdatedAt" = EXCLUDED."UpdatedAt",
                "UserId" = EXCLUDED."UserId",
                "P256dh" = EXCLUDED."P256dh",
                "Auth" = EXCLUDED."Auth",
                "UserAgent" = EXCLUDED."UserAgent",
                "DeletedAt" = NULL
            """, ct);
    }

    public async Task<bool> HasSubscriptionAsync(string userId, string? endpoint, CancellationToken ct = default)
    {
        if (!IsSupportedEndpoint(endpoint)) return false;
        await using var db = await dbFactory.CreateDbContextAsync(ct);
        return await db.WebPushSubscriptions.AnyAsync(x => x.UserId == userId && x.Endpoint == endpoint, ct);
    }

    public async Task RemoveSubscriptionAsync(string userId, string endpoint, CancellationToken ct = default)
    {
        await using var db = await dbFactory.CreateDbContextAsync(ct);
        var sub = await db.WebPushSubscriptions
            .FirstOrDefaultAsync(x => x.UserId == userId && x.Endpoint == endpoint, ct);
        if (sub is not null)
        {
            db.WebPushSubscriptions.Remove(sub);
            await db.SaveChangesAsync(ct);
        }
    }

    public async Task SendToUserAsync(
        string userId,
        string title,
        string body,
        string url = "/appointments",
        string tag = "benobat-appointment",
        CancellationToken ct = default)
    {
        try
        {
            await using var db = await dbFactory.CreateDbContextAsync(ct);
            var subscriptions = await db.WebPushSubscriptions
                .Where(x => x.UserId == userId)
                .ToListAsync(ct);

            if (subscriptions.Count == 0) return;

            var (publicKey, privateKey) = await GetOrCreateVapidKeysAsync(ct);
            var subject = configuration["WebPush:Subject"] ?? "mailto:support@benobat.ir";
            var payloadJson = JsonSerializer.Serialize(new { title, body, url, tag });
            var payloadBytes = Encoding.UTF8.GetBytes(payloadJson);

            var client = httpClientFactory.CreateClient("WebPush");
            var expired = new List<WebPushSubscription>();

            foreach (var sub in subscriptions)
            {
                if (!IsSupportedEndpoint(sub.Endpoint)) continue;
                try
                {
                    var uri = new Uri(sub.Endpoint);
                    var audience = $"{uri.Scheme}://{uri.Authority}";
                    var jwt = CreateVapidJwt(audience, subject, publicKey, privateKey);
                    var encryptedBody = EncryptAes128Gcm(payloadBytes, Base64UrlDecode(sub.P256dh), Base64UrlDecode(sub.Auth));

                    using var req = new HttpRequestMessage(HttpMethod.Post, uri);
                    req.Headers.TryAddWithoutValidation("Authorization", $"vapid t={jwt}, k={publicKey}");
                    req.Headers.TryAddWithoutValidation("TTL", "86400");
                    req.Headers.TryAddWithoutValidation("Urgency", "high");
                    req.Content = new ByteArrayContent(encryptedBody);
                    req.Content.Headers.ContentType = new MediaTypeHeaderValue("application/octet-stream");
                    req.Content.Headers.ContentEncoding.Add("aes128gcm");

                    using var res = await client.SendAsync(req, ct);
                    if (res.StatusCode == HttpStatusCode.Gone || res.StatusCode == HttpStatusCode.NotFound)
                    {
                        expired.Add(sub);
                    }
                    else if (res.IsSuccessStatusCode)
                    {
                        sub.LastSuccessUtc = DateTimeOffset.UtcNow;
                    }
                    else
                    {
                        logger.LogWarning("Web Push delivery to {Host} failed with status {Status}", uri.Host, res.StatusCode);
                    }
                }
                catch (Exception ex)
                {
                    logger.LogWarning("Web Push delivery for subscription {SubscriptionId} failed ({ErrorType})", sub.Id, ex.GetType().Name);
                }
            }

            if (expired.Count > 0)
            {
                db.WebPushSubscriptions.RemoveRange(expired);
            }

            await db.SaveChangesAsync(ct);
        }
        catch (Exception ex)
        {
            logger.LogWarning(ex, "Unexpected error sending WebPush to user {UserId}", userId);
        }
    }

    private static string CreateVapidJwt(string audience, string subject, string publicKeyB64, string privateKeyB64)
    {
        var headerJson = """{"typ":"JWT","alg":"ES256"}""";
        var exp = DateTimeOffset.UtcNow.AddHours(12).ToUnixTimeSeconds();
        var claimsJson = JsonSerializer.Serialize(new { aud = audience, exp, sub = subject });

        var header = Base64UrlEncode(Encoding.UTF8.GetBytes(headerJson));
        var claims = Base64UrlEncode(Encoding.UTF8.GetBytes(claimsJson));
        var unsigned = $"{header}.{claims}";

        var pubBytes = Base64UrlDecode(publicKeyB64);
        var privBytes = Base64UrlDecode(privateKeyB64);

        var ecParams = new ECParameters
        {
            Curve = ECCurve.NamedCurves.nistP256,
            D = privBytes,
            Q = new ECPoint
            {
                X = pubBytes[1..33],
                Y = pubBytes[33..65]
            }
        };

        using var ecdsa = ECDsa.Create(ecParams);
        var sig = ecdsa.SignData(Encoding.UTF8.GetBytes(unsigned), HashAlgorithmName.SHA256, DSASignatureFormat.IeeeP1363FixedFieldConcatenation);
        return $"{unsigned}.{Base64UrlEncode(sig)}";
    }

    // RFC 8291 (Message Encryption for Web Push) using aes128gcm content encoding
    private static byte[] EncryptAes128Gcm(byte[] plaintext, byte[] uaPublicBytes, byte[] authSecret)
    {
        using var uaEcdh = ECDiffieHellman.Create(new ECParameters
        {
            Curve = ECCurve.NamedCurves.nistP256,
            Q = new ECPoint
            {
                X = uaPublicBytes[1..33],
                Y = uaPublicBytes[33..65]
            }
        });

        using var asEcdh = ECDiffieHellman.Create(ECCurve.NamedCurves.nistP256);
        var asParams = asEcdh.ExportParameters(includePrivateParameters: false);
        var asPublicBytes = new byte[65];
        asPublicBytes[0] = 0x04;
        Buffer.BlockCopy(asParams.Q.X!, 0, asPublicBytes, 1, 32);
        Buffer.BlockCopy(asParams.Q.Y!, 0, asPublicBytes, 33, 32);

        var ecdhSecret = asEcdh.DeriveRawSecretAgreement(uaEcdh.PublicKey);

        var keyInfoPrefix = "WebPush: info\0"u8.ToArray();
        var keyInfo = new byte[keyInfoPrefix.Length + uaPublicBytes.Length + asPublicBytes.Length];
        Buffer.BlockCopy(keyInfoPrefix, 0, keyInfo, 0, keyInfoPrefix.Length);
        Buffer.BlockCopy(uaPublicBytes, 0, keyInfo, keyInfoPrefix.Length, uaPublicBytes.Length);
        Buffer.BlockCopy(asPublicBytes, 0, keyInfo, keyInfoPrefix.Length + uaPublicBytes.Length, asPublicBytes.Length);

        var ikm = HKDF.DeriveKey(HashAlgorithmName.SHA256, ecdhSecret, 32, authSecret, keyInfo);

        var salt = RandomNumberGenerator.GetBytes(16);
        var cek = HKDF.DeriveKey(HashAlgorithmName.SHA256, ikm, 16, salt, "Content-Encoding: aes128gcm\0"u8.ToArray());
        var nonce = HKDF.DeriveKey(HashAlgorithmName.SHA256, ikm, 12, salt, "Content-Encoding: nonce\0"u8.ToArray());

        // Plaintext + 0x02 delimiter (last record)
        var padded = new byte[plaintext.Length + 1];
        Buffer.BlockCopy(plaintext, 0, padded, 0, plaintext.Length);
        padded[^1] = 0x02;

        var ciphertext = new byte[padded.Length];
        var tag = new byte[16];
        using (var aes = new AesGcm(cek, 16))
        {
            aes.Encrypt(nonce, padded, ciphertext, tag);
        }

        // Header: salt (16) || rs (4, big-endian 4096) || idlen (1 = 65) || keyid (65)
        const uint recordSize = 4096;
        var header = new byte[16 + 4 + 1 + 65];
        Buffer.BlockCopy(salt, 0, header, 0, 16);
        header[16] = (byte)(recordSize >> 24);
        header[17] = (byte)(recordSize >> 16);
        header[18] = (byte)(recordSize >> 8);
        header[19] = unchecked((byte)recordSize);
        header[20] = (byte)asPublicBytes.Length;
        Buffer.BlockCopy(asPublicBytes, 0, header, 21, asPublicBytes.Length);

        var result = new byte[header.Length + ciphertext.Length + tag.Length];
        Buffer.BlockCopy(header, 0, result, 0, header.Length);
        Buffer.BlockCopy(ciphertext, 0, result, header.Length, ciphertext.Length);
        Buffer.BlockCopy(tag, 0, result, header.Length + ciphertext.Length, tag.Length);
        return result;
    }

    private static string Base64UrlEncode(byte[] bytes) =>
        Convert.ToBase64String(bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_');

    private static byte[] Base64UrlDecode(string input)
    {
        var s = input.Replace('-', '+').Replace('_', '/');
        switch (s.Length % 4)
        {
            case 2: s += "=="; break;
            case 3: s += "="; break;
        }
        return Convert.FromBase64String(s);
    }
}
