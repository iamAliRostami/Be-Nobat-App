using BeNobat.Web.Domain;
using BeNobat.Web.Infrastructure;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace BeNobat.Web.Application;

public sealed record MoveAppointmentResult(bool Success, string? Error = null, int StatusCode = 200);

public static class AppointmentMoveService
{
    public static async Task<MoveAppointmentResult> MoveOrSwapAsync(
        AppDbContext db,
        Guid appointmentId,
        DateTimeOffset targetStartsAt,
        Guid? swapWithAppointmentId,
        bool allowOverlap,
        CancellationToken ct = default)
    {
        var appt = await db.Appointments
            .Include(a => a.Branch)
            .FirstOrDefaultAsync(a => a.Id == appointmentId && a.DeletedAt == null, ct);

        if (appt is null)
            return new MoveAppointmentResult(false, "نوبت مورد نظر یافت نشد.", 404);

        if (appt.Status is not (AppointmentStatus.Pending or AppointmentStatus.Confirmed))
            return new MoveAppointmentResult(false, "فقط نوبت‌های در انتظار یا تأییدشده قابل جابجایی هستند.", 409);

        var durationA = Math.Max(15, (int)Math.Round((appt.EndsAt - appt.StartsAt).TotalMinutes));
        var now = DateTimeOffset.UtcNow;

        if (swapWithAppointmentId is Guid otherId && otherId != Guid.Empty)
        {
            if (otherId == appt.Id)
                return new MoveAppointmentResult(false, "امکان جابجایی نوبت با خودش وجود ندارد.", 400);

            var other = await db.Appointments
                .FirstOrDefaultAsync(a => a.Id == otherId && a.DeletedAt == null, ct);

            if (other is null)
                return new MoveAppointmentResult(false, "نوبت مقصد برای جابجایی یافت نشد.", 404);

            if (other.Status is not (AppointmentStatus.Pending or AppointmentStatus.Confirmed))
                return new MoveAppointmentResult(false, "نوبت مقصد باید در وضعیت در انتظار یا تأییدشده باشد.", 409);

            if (other.BranchId != appt.BranchId)
                return new MoveAppointmentResult(false, "امکان جابجایی دو نوبت از شعبه‌های متفاوت وجود ندارد.", 400);

            if (other.StartsAt == appt.StartsAt)
                return new MoveAppointmentResult(false, "دو نوبت هم‌اکنون در یک زمان هستند و نیازی به تعویض زمان ندارند.", 400);

            var durationB = Math.Max(15, (int)Math.Round((other.EndsAt - other.StartsAt).TotalMinutes));
            var oldAStart = appt.StartsAt;
            var oldBStart = other.StartsAt;
            var origAResourceId = appt.ResourceId;

            await using var tx = await db.Database.BeginTransactionAsync(ct);
            try
            {
                // Clear ResourceId briefly so PostgreSQL's non-deferrable exclusion constraint
                // does not reject intermediate states while swapping two appointments of the same provider.
                appt.ResourceId = null;
                await db.SaveChangesAsync(ct);

                other.StartsAt = oldAStart;
                other.EndsAt = oldAStart.AddMinutes(durationB);
                other.UpdatedAt = now;
                await db.SaveChangesAsync(ct);

                appt.StartsAt = oldBStart;
                appt.EndsAt = oldBStart.AddMinutes(durationA);
                appt.ResourceId = origAResourceId;
                appt.UpdatedAt = now;
                await db.SaveChangesAsync(ct);

                await tx.CommitAsync(ct);
                return new MoveAppointmentResult(true);
            }
            catch (DbUpdateException ex) when (ex.InnerException is PostgresException { SqlState: PostgresErrorCodes.ExclusionViolation })
            {
                await tx.RollbackAsync(ct);
                return new MoveAppointmentResult(false, "جابجایی این دو نوبت با نوبت دیگری برای ارائه‌دهنده تداخل دارد.", 409);
            }
        }

        var newStart = targetStartsAt.ToUniversalTime();
        if (newStart == appt.StartsAt)
            return new MoveAppointmentResult(false, "زمان انتخاب‌شده با زمان فعلی نوبت یکسان است.", 400);

        var newEnd = newStart.AddMinutes(durationA);

        if (!allowOverlap)
        {
            var hasOverlap = await db.Appointments.AnyAsync(a =>
                a.Id != appt.Id &&
                a.DeletedAt == null &&
                a.BranchId == appt.BranchId &&
                (a.Status == AppointmentStatus.Pending || a.Status == AppointmentStatus.Confirmed) &&
                (appt.ResourceId == null || a.ResourceId == null || a.ResourceId == appt.ResourceId) &&
                a.StartsAt < newEnd && a.EndsAt > newStart, ct);

            if (hasOverlap)
                return new MoveAppointmentResult(false, "در این ساعت نوبت فعال دیگری ثبت شده است. می‌توانید گزینهٔ «تعویض دو نوبت» یا «افزودن به عنوان نوبت دیگر» را انتخاب کنید.", 409);
        }

        appt.StartsAt = newStart;
        appt.EndsAt = newEnd;
        appt.UpdatedAt = now;

        try
        {
            await db.SaveChangesAsync(ct);
            return new MoveAppointmentResult(true);
        }
        catch (DbUpdateException ex) when (ex.InnerException is PostgresException { SqlState: PostgresErrorCodes.ExclusionViolation })
        {
            return new MoveAppointmentResult(false, "این ارائه‌دهنده در ساعت انتخاب‌شده نوبت فعال دیگری دارد. می‌توانید گزینهٔ «تعویض دو نوبت» را انتخاب کنید.", 409);
        }
    }
}
