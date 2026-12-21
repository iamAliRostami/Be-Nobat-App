using BeNobat.Web.Infrastructure;

namespace BeNobat.Web.Application;

public static class BookingReceipt
{
    public const int MaxBytes = 5 * 1024 * 1024;
    private const int MaxBase64Length = ((MaxBytes + 2) / 3) * 4;

    internal static BookingFailure? Read(string? base64, string? contentType, out byte[]? bytes, out string? mediaType)
    {
        bytes = null;
        mediaType = null;
        if (string.IsNullOrEmpty(base64)) return null;
        if (base64.Length > MaxBase64Length) return BookingFailure.DepositReceiptTooLarge;

        byte[] decoded;
        try { decoded = Convert.FromBase64String(base64); }
        catch (FormatException) { return BookingFailure.InvalidDepositReceipt; }

        if (decoded.Length > MaxBytes) return BookingFailure.DepositReceiptTooLarge;
        var normalized = ImageFile.NormalizeContentType(contentType);
        if (!ImageFile.MatchesSignature(decoded, normalized)) return BookingFailure.InvalidDepositReceipt;

        bytes = decoded;
        mediaType = normalized;
        return null;
    }
}
