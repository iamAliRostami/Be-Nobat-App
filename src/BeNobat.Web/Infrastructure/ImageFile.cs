namespace BeNobat.Web.Infrastructure;

internal static class ImageFile
{
    internal static string? NormalizeContentType(string? contentType) => contentType?.Trim().ToLowerInvariant();

    internal static bool MatchesSignature(ReadOnlySpan<byte> bytes, string? contentType) => contentType switch
    {
        "image/png" => bytes.StartsWith<byte>([137, 80, 78, 71, 13, 10, 26, 10]),
        "image/jpeg" => bytes.StartsWith<byte>([255, 216, 255]),
        "image/webp" => bytes.Length >= 12 && bytes.StartsWith("RIFF"u8) && bytes.Slice(8, 4).SequenceEqual("WEBP"u8),
        _ => false,
    };
}
