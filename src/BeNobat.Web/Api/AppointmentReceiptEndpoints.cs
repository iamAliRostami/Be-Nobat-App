using BeNobat.Web.Infrastructure;
using Microsoft.AspNetCore.Identity;
using Microsoft.EntityFrameworkCore;

namespace BeNobat.Web.Api;

public static class AppointmentReceiptEndpoints
{
    public static void MapAppointmentReceiptMedia(this IEndpointRouteBuilder endpoints) =>
        endpoints.MapGet("/media/appointment/{appointmentId:guid}/receipt", Get)
            .RequireAuthorization(policy => policy.AddAuthenticationSchemes(IdentityConstants.ApplicationScheme)
                .RequireAuthenticatedUser());

    internal static string ApiUrl(Guid appointmentId) => $"/api/v1/appointments/{appointmentId}/receipt";

    internal static async Task<IResult> Get(Guid appointmentId, HttpContext http, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        http.Response.Headers.CacheControl = "private, no-store";
        http.Response.Headers["X-Content-Type-Options"] = "nosniff";

        var userId = scope.UserId;
        if (userId == Guid.Empty) return Results.NotFound();

        var query = db.Appointments.IgnoreQueryFilters().AsNoTracking()
            .Where(a => a.Id == appointmentId && a.DeletedAt == null && a.DepositReceiptData != null);
        if (!scope.IsPlatform)
        {
            var managed = scope.Branches(managed: true);
            query = query.Where(a => a.CustomerId == userId || managed.Any(b => b.Id == a.BranchId));
        }

        var receipt = await query.Select(a => new { a.DepositReceiptData, a.DepositReceiptContentType }).SingleOrDefaultAsync(ct);
        var mediaType = ImageFile.NormalizeContentType(receipt?.DepositReceiptContentType);
        if (receipt?.DepositReceiptData is not { } bytes || mediaType is null || !ImageFile.MatchesSignature(bytes, mediaType))
            return Results.NotFound();

        return Results.File(bytes, mediaType);
    }
}
