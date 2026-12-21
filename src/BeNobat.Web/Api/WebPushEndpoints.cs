using System.Security.Claims;
using BeNobat.Web.Application;

namespace BeNobat.Web.Api;

public static class WebPushEndpoints
{
    public sealed record WebPushSubscribeInput(string Endpoint, string P256dh, string Auth);
    public sealed record WebPushUnsubscribeInput(string Endpoint);

    public static RouteGroupBuilder MapWebPushEndpoints(this RouteGroupBuilder api)
    {
        var group = api.MapGroup("/webpush").RequireAuthorization();

        group.MapGet("/public-key", async (WebPushService push, CancellationToken ct) =>
        {
            var (publicKey, _) = await push.GetOrCreateVapidKeysAsync(ct);
            return Results.Ok(new { publicKey });
        });

        group.MapPost("/status", async (WebPushUnsubscribeInput input, HttpContext http, WebPushService push, CancellationToken ct) =>
        {
            var userId = http.User.FindFirstValue(ClaimTypes.NameIdentifier);
            if (string.IsNullOrWhiteSpace(userId)) return Results.Unauthorized();
            return Results.Ok(new { subscribed = await push.HasSubscriptionAsync(userId, input.Endpoint, ct) });
        });

        group.MapPost("/subscribe", async (
            WebPushSubscribeInput input,
            HttpContext http,
            WebPushService push,
            CancellationToken ct) =>
        {
            var userId = http.User.FindFirstValue(ClaimTypes.NameIdentifier);
            if (string.IsNullOrWhiteSpace(userId))
            {
                return Results.Unauthorized();
            }

            if (!WebPushService.IsSupportedEndpoint(input.Endpoint) ||
                input.P256dh?.Length != 87 ||
                input.Auth?.Length != 22)
            {
                return Results.BadRequest(new { error = "اطلاعات اشتراک نوتیفیکیشن ناقص است." });
            }

            var ua = http.Request.Headers.UserAgent.ToString();
            await push.UpsertSubscriptionAsync(userId, input.Endpoint, input.P256dh, input.Auth, ua, ct);
            return Results.Ok(new { subscribed = true });
        });

        group.MapPost("/unsubscribe", async (
            WebPushUnsubscribeInput input,
            HttpContext http,
            WebPushService push,
            CancellationToken ct) =>
        {
            var userId = http.User.FindFirstValue(ClaimTypes.NameIdentifier);
            if (string.IsNullOrWhiteSpace(userId))
            {
                return Results.Unauthorized();
            }

            if (!string.IsNullOrWhiteSpace(input.Endpoint))
            {
                await push.RemoveSubscriptionAsync(userId, input.Endpoint, ct);
            }

            return Results.Ok(new { subscribed = false });
        });

        return api;
    }
}
