using BeNobat.Web.Domain;
using BeNobat.Web.Infrastructure;
using BeNobat.Web.Security;
using Microsoft.AspNetCore.Identity;
using Microsoft.EntityFrameworkCore;

namespace BeNobat.Web.Application;

/// <summary>
/// حذف دائمی کسب‌وکار و تمام داده‌های وابسته‌ی آن بدون حذف یا غیرفعال کردن حساب‌های کاربری اعضا و مالک.
/// </summary>
public static class BusinessDeletionService
{
    public static async Task<bool> DeletePermanentlyAsync(
        AppDbContext db,
        UserManager<AppUser>? users,
        Guid businessId,
        CancellationToken ct = default)
    {
        var exists = await db.Businesses.IgnoreQueryFilters()
            .AnyAsync(b => b.Id == businessId, ct);
        if (!exists) return false;

        var branchIds = await db.Branches.IgnoreQueryFilters()
            .Where(b => b.BusinessId == businessId)
            .Select(b => b.Id)
            .ToListAsync(ct);

        var serviceIds = await db.Services.IgnoreQueryFilters()
            .Where(s => s.BusinessId == businessId)
            .Select(s => s.Id)
            .ToListAsync(ct);

        var resourceIds = branchIds.Count == 0
            ? new List<Guid>()
            : await db.Resources.IgnoreQueryFilters()
                .Where(r => branchIds.Contains(r.BranchId))
                .Select(r => r.Id)
                .ToListAsync(ct);

        var affectedUserIds = branchIds.Count == 0
            ? new List<Guid>()
            : await db.BranchMemberships.IgnoreQueryFilters()
                .Where(m => branchIds.Contains(m.BranchId))
                .Select(m => m.UserId)
                .Distinct()
                .ToListAsync(ct);

        await db.CustomerReviews.IgnoreQueryFilters()
            .Where(r => r.BusinessId == businessId)
            .ExecuteDeleteAsync(ct);

        await db.Reviews.IgnoreQueryFilters()
            .Where(r => r.BusinessId == businessId)
            .ExecuteDeleteAsync(ct);

        if (branchIds.Count > 0 || serviceIds.Count > 0)
        {
            var appointmentIds = await db.Appointments.IgnoreQueryFilters()
                .Where(a => branchIds.Contains(a.BranchId) || serviceIds.Contains(a.ServiceId))
                .Select(a => a.Id)
                .ToListAsync(ct);

            if (appointmentIds.Count > 0)
            {
                await db.AppointmentServices.IgnoreQueryFilters()
                    .Where(x => appointmentIds.Contains(x.AppointmentId) || serviceIds.Contains(x.ServiceId))
                    .ExecuteDeleteAsync(ct);

                await db.Appointments.IgnoreQueryFilters()
                    .Where(a => appointmentIds.Contains(a.Id))
                    .ExecuteDeleteAsync(ct);
            }
            else if (serviceIds.Count > 0)
            {
                await db.AppointmentServices.IgnoreQueryFilters()
                    .Where(x => serviceIds.Contains(x.ServiceId))
                    .ExecuteDeleteAsync(ct);
            }
        }

        await db.AvailabilityRules.IgnoreQueryFilters()
            .Where(r => r.BusinessId == businessId)
            .ExecuteDeleteAsync(ct);

        if (serviceIds.Count > 0 || resourceIds.Count > 0)
        {
            await db.ServiceResources.IgnoreQueryFilters()
                .Where(x => serviceIds.Contains(x.ServiceId) || resourceIds.Contains(x.ResourceId))
                .ExecuteDeleteAsync(ct);
        }

        if (branchIds.Count > 0 || serviceIds.Count > 0)
        {
            await db.BranchServices.IgnoreQueryFilters()
                .Where(x => branchIds.Contains(x.BranchId) || serviceIds.Contains(x.ServiceId))
                .ExecuteDeleteAsync(ct);
        }

        if (resourceIds.Count > 0)
        {
            await db.ResourceGalleryItems.IgnoreQueryFilters()
                .Where(x => resourceIds.Contains(x.ResourceId))
                .ExecuteDeleteAsync(ct);

            await db.Resources.IgnoreQueryFilters()
                .Where(r => resourceIds.Contains(r.Id))
                .ExecuteDeleteAsync(ct);
        }

        if (branchIds.Count > 0)
        {
            await db.BranchGalleryItems.IgnoreQueryFilters()
                .Where(x => branchIds.Contains(x.BranchId))
                .ExecuteDeleteAsync(ct);

            await db.BranchMemberships.IgnoreQueryFilters()
                .Where(m => branchIds.Contains(m.BranchId))
                .ExecuteDeleteAsync(ct);

            await db.Branches.IgnoreQueryFilters()
                .Where(b => branchIds.Contains(b.Id))
                .ExecuteDeleteAsync(ct);
        }

        if (serviceIds.Count > 0)
        {
            await db.Services.IgnoreQueryFilters()
                .Where(s => serviceIds.Contains(s.Id))
                .ExecuteDeleteAsync(ct);
        }

        await db.FavoriteBusinesses.IgnoreQueryFilters()
            .Where(f => f.BusinessId == businessId)
            .ExecuteDeleteAsync(ct);

        await db.BusinessGalleryItems.IgnoreQueryFilters()
            .Where(g => g.BusinessId == businessId)
            .ExecuteDeleteAsync(ct);

        await db.BusinessRequests.IgnoreQueryFilters()
            .Where(r => r.ApprovedBusinessId == businessId)
            .ExecuteUpdateAsync(s => s.SetProperty(r => r.ApprovedBusinessId, (Guid?)null), ct);

        await db.Businesses.IgnoreQueryFilters()
            .Where(b => b.Id == businessId)
            .ExecuteDeleteAsync(ct);

        if (users is not null && affectedUserIds.Count > 0)
        {
            foreach (var uid in affectedUserIds)
            {
                var user = await users.FindByIdAsync(uid.ToString());
                if (user is not null)
                {
                    await TeamRoleSync.SyncAsync(users, db, user);
                }
            }
        }

        return true;
    }
}
