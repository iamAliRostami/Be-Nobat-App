using BeNobat.Web.Domain;
using BeNobat.Web.Infrastructure;
using Microsoft.AspNetCore.Identity;
using Microsoft.EntityFrameworkCore;

namespace BeNobat.Web.Security;

/// <summary>
/// عضویت‌های شعبه (BranchMembership) «منبع حقیقت» نقش تیمی هستند و نقش سراسری Identity
/// (Owner/Manager/Staff) فقط برای ورود به صفحه‌های پنل لازم است. این کلاس نقش سراسری را
/// بر اساس بالاترین نقش عضویت‌های فعلی هم‌گام می‌کند؛ بنابراین حذف کسی از آخرین شعبه‌اش،
/// دسترسی پنل او را هم می‌گیرد (قبلاً نقش سراسری برای همیشه می‌ماند).
/// نقش‌های PlatformAdmin و Customer دست‌نخورده می‌مانند.
/// </summary>
public static class TeamRoleSync
{
    private static readonly string[] TeamRoles = [AppRoles.Owner, AppRoles.Manager, AppRoles.Staff];

    public static int Rank(string? role) => role switch
    {
        AppRoles.Owner => 3,
        AppRoles.Manager => 2,
        AppRoles.Staff => 1,
        _ => 0,
    };

    public static async Task SyncAsync(UserManager<AppUser> users, AppDbContext db, AppUser user)
    {
        var membershipRoles = await db.BranchMemberships
            .Where(m => m.UserId == user.Id && m.DeletedAt == null)
            .Select(m => m.Role)
            .ToListAsync();

        var targetRoles = membershipRoles
            .SelectMany(r => r.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
            .Distinct()
            .Where(r => TeamRoles.Contains(r))
            .ToList();

        var current = await users.GetRolesAsync(user);
        var toRemove = current.Where(r => TeamRoles.Contains(r) && !targetRoles.Contains(r)).ToList();
        var toAdd = targetRoles.Where(r => !current.Contains(r)).ToList();

        if (toRemove.Count > 0) Ensure(await users.RemoveFromRolesAsync(user, toRemove));
        if (toAdd.Count > 0) Ensure(await users.AddToRolesAsync(user, toAdd));
        // Do not rotate SecurityStamp here: MobileBearerHandler loads fresh roles on every request
        // and rotating the stamp revokes the customer's active mobile/web session when a business
        // is approved or deleted.

        await EnsureStaffResourcesAsync(db, user);
    }

    private static async Task EnsureStaffResourcesAsync(AppDbContext db, AppUser user)
    {
        var staffBranchIds = await db.BranchMemberships
            .Where(m => m.UserId == user.Id && m.DeletedAt == null)
            .Select(m => new { m.BranchId, m.Role })
            .ToListAsync();

        var targetBranchIds = staffBranchIds
            .Where(m => m.Role
                .Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
                .Any(r => string.Equals(r, AppRoles.Staff, StringComparison.OrdinalIgnoreCase)))
            .Select(m => m.BranchId)
            .Distinct()
            .ToList();

        if (targetBranchIds.Count == 0) return;

        var existingResources = await db.Resources
            .IgnoreQueryFilters()
            .Where(r => r.UserId == user.Id && targetBranchIds.Contains(r.BranchId))
            .ToListAsync();

        var displayName = !string.IsNullOrWhiteSpace(user.DisplayName)
            ? user.DisplayName.Trim()
            : (user.Email ?? user.PhoneNumber ?? "پرسنل");

        var changed = false;
        foreach (var branchId in targetBranchIds)
        {
            var existing = existingResources.FirstOrDefault(r => r.BranchId == branchId);
            if (existing is null)
            {
                db.Resources.Add(new Resource
                {
                    BranchId = branchId,
                    UserId = user.Id,
                    Kind = "staff",
                    Name = displayName,
                });
                changed = true;
            }
            else if (existing.DeletedAt is not null)
            {
                existing.DeletedAt = null;
                existing.UpdatedAt = DateTimeOffset.UtcNow;
                changed = true;
            }
        }

        if (changed)
        {
            await db.SaveChangesAsync();
        }
    }

    private static void Ensure(IdentityResult result)
    {
        if (!result.Succeeded) throw new InvalidOperationException(string.Join("; ", result.Errors.Select(e => e.Description)));
    }
}
