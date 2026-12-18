using System.Security.Cryptography;
using System.Text.RegularExpressions;
using BeNobat.Web.Application;
using BeNobat.Web.Domain;
using BeNobat.Web.Infrastructure;
using BeNobat.Web.Security;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Identity;
using Microsoft.EntityFrameworkCore;

namespace BeNobat.Web.Api;

/// <summary>Tenant-scoped JSON operations used by mobile business and platform managers.</summary>
public static class ManagementEndpoints
{
    private static readonly string[] TeamRoles = [AppRoles.Owner, AppRoles.Manager, AppRoles.Staff];

    public static RouteGroupBuilder MapManagementEndpoints(this RouteGroupBuilder root)
    {
        var admin = root.MapGroup("/admin").WithTags("Management")
            .RequireAuthorization(policy => policy.AddAuthenticationSchemes("MobileBearer").RequireAuthenticatedUser());
        admin.MapGet("/dashboard", Dashboard);
        admin.MapGet("/analytics", Analytics);
        admin.MapGet("/context", ManagementContext);
        admin.MapGet("/accounts", LookupAccount);
        admin.MapGet("/businesses", ListBusinesses);
        admin.MapPost("/businesses/{id:guid}/avatar", UploadBusinessAvatar);
        admin.MapPost("/businesses/{id:guid}/header", UploadBusinessHeader);
        admin.MapGet("/businesses/{id:guid}/gallery", ListBusinessGallery);
        admin.MapPost("/businesses/{id:guid}/gallery", AddBusinessGalleryItem);
        admin.MapDelete("/businesses/gallery/{id:guid}", DeleteBusinessGalleryItem);

        admin.MapPost("/branches/{id:guid}/avatar", UploadBranchAvatar);
        admin.MapPost("/branches/{id:guid}/header", UploadBranchHeader);
        admin.MapGet("/branches/{id:guid}/gallery", ListBranchGallery);
        admin.MapPost("/branches/{id:guid}/gallery", AddBranchGalleryItem);
        admin.MapDelete("/branches/gallery/{id:guid}", DeleteBranchGalleryItem);
        admin.MapPost("/branches/{id:guid}/receipt", UploadBranchReceipt);
        admin.MapPost("/businesses/{id:guid}/renew", RenewBusinessPlan);

        admin.MapPost("/resources/{id:guid}/avatar", UploadResourceAvatar);
        admin.MapGet("/resources/{id:guid}/gallery", ListResourceGallery);
        admin.MapPost("/resources/{id:guid}/gallery", AddResourceGalleryItem);
        admin.MapDelete("/resources/gallery/{id:guid}", DeleteResourceGalleryItem);
        admin.MapGet("/businesses/{id:guid}", GetBusiness);
        admin.MapPut("/businesses/{id:guid}", UpdateBusiness);
        admin.MapGet("/branches", ListBranches);
        admin.MapGet("/branches/{id:guid}", GetBranch);
        admin.MapPost("/branches", CreateBranch);
        admin.MapPut("/branches/{id:guid}", UpdateBranch);
        admin.MapPut("/branches/{id:guid}/active", SetBranchActive);
        admin.MapDelete("/branches/{id:guid}", DeleteBranch);
        admin.MapGet("/resources", ListResources);
        admin.MapGet("/resources/{id:guid}", GetResource);
        admin.MapPost("/resources", CreateResource);
        admin.MapPut("/resources/{id:guid}", UpdateResource);
        admin.MapPut("/resources/{id:guid}/active", SetResourceActive);
        admin.MapDelete("/resources/{id:guid}", DeleteResource);
        admin.MapGet("/memberships", ListMemberships);
        admin.MapPost("/memberships", CreateMembership);
        admin.MapPut("/memberships/{id:guid}", UpdateMembership);
        admin.MapDelete("/memberships/{id:guid}", DeleteMembership);
        admin.MapGet("/team", ListTeam);
        admin.MapPost("/team", CreateTeamMember);
        admin.MapPut("/team/{userId:guid}/role", UpdateTeamMemberRole);
        admin.MapGet("/customers", ListCustomers);
        admin.MapPost("/customers", CreateCustomer);
        admin.MapPut("/people/{id:guid}/active", SetPersonActive);
        admin.MapGet("/services", ListServices);
        admin.MapGet("/services/{id:guid}", GetService);
        admin.MapPost("/services", CreateService);
        admin.MapPut("/services/{id:guid}", UpdateService);
        admin.MapPut("/services/{id:guid}/active", SetServiceActive);
        admin.MapDelete("/services/{id:guid}", DeleteService);
        admin.MapGet("/branches/{branchId:guid}/services", ListBranchServices);
        admin.MapPut("/branches/{branchId:guid}/services/{serviceId:guid}", AssignBranchService);
        admin.MapDelete("/branches/{branchId:guid}/services/{serviceId:guid}", RemoveBranchService);
        admin.MapGet("/resources/{resourceId:guid}/services", ListResourceServices);
        admin.MapPut("/resources/{resourceId:guid}/services", AssignResourceServices);
        admin.MapGet("/availability", ListAvailability);
        admin.MapPost("/availability", CreateAvailability);
        admin.MapPut("/availability/{id:guid}", UpdateAvailability);
        admin.MapDelete("/availability/{id:guid}", DeleteAvailability);
        admin.MapGet("/appointments", ListAppointments);
        admin.MapGet("/calendar", ListAppointments);
        admin.MapGet("/appointments/{id:guid}", GetAppointment);
        admin.MapGet("/appointments/{id:guid}/reschedule-options", GetRescheduleOptions);
        admin.MapPut("/appointments/{id:guid}/status", ChangeAppointmentStatus);
        admin.MapPost("/appointments/{id:guid}/move", MoveAppointment);
        admin.MapPost("/appointments/walk-in", CreateWalkInAppointment);
        admin.MapGet("/reviews", ListReviews);
        admin.MapPut("/reviews/{id:guid}/moderation", ModerateReview);
        admin.MapPut("/reviews/{id:guid}/reply", ReplyToReview);
        admin.MapDelete("/reviews/{id:guid}", DeleteReview);
        admin.MapPut("/reviews/{id:guid}/active", SetReviewActive);
        admin.MapGet("/customer-reviews", ListCustomerReviews);
        admin.MapGet("/customer-reviews/pending", PendingCustomerReviews);
        admin.MapPost("/customer-reviews", CreateCustomerReview);
        admin.MapPut("/customer-reviews/{id:guid}", UpdateCustomerReview);
        admin.MapDelete("/customer-reviews/{id:guid}", DeleteCustomerReview);
        admin.MapGet("/system-messages", ListSystemMessages);
        admin.MapPost("/system-messages/{id:guid}/read", MarkSystemMessageRead);
        admin.MapPost("/system-messages/read-all", MarkAllSystemMessagesRead);
        admin.MapGet("/sidebar-badges", GetSidebarBadges);

        var platform = root.MapGroup("/platform").WithTags("Platform")
            .RequireAuthorization(policy => policy.AddAuthenticationSchemes("MobileBearer")
                .RequireAuthenticatedUser().RequireRole(AppRoles.PlatformAdmin));
        platform.MapGet("/businesses", ListPlatformBusinesses);
        platform.MapGet("/businesses/{id:guid}", GetPlatformBusiness);
        platform.MapPost("/businesses", CreateBusiness);
        platform.MapPut("/businesses/{id:guid}", UpdatePlatformBusiness);
        platform.MapPut("/businesses/{id:guid}/plan", AdjustBusinessPlan);
        platform.MapPut("/businesses/{id:guid}/active", SetBusinessActive);
        platform.MapDelete("/businesses/{id:guid}", DeleteBusiness);
        platform.MapGet("/catalog", ListCatalog);
        platform.MapGet("/catalog/{id:guid}", GetCatalog);
        platform.MapPost("/catalog", CreateCatalog);
        platform.MapPut("/catalog/{id:guid}", UpdateCatalog);
        platform.MapPut("/catalog/{id:guid}/active", SetCatalogActive);
        platform.MapDelete("/catalog/{id:guid}", DeleteCatalog);
        platform.MapGet("/categories", ListCategories);
        platform.MapPost("/categories", CreateCategory);
        platform.MapPut("/categories/{id:guid}", UpdateCategory);
        platform.MapPut("/categories/{id:guid}/active", SetCategoryActive);
        platform.MapDelete("/categories/{id:guid}", DeleteCategory);
        platform.MapGet("/users", ListUsers);
        platform.MapGet("/users/{id:guid}", GetUser);
        platform.MapPost("/users", CreateUser);
        platform.MapPut("/users/{id:guid}", UpdateUser);
        platform.MapPut("/users/{id:guid}/roles", SetUserRoles);
        platform.MapPut("/users/{id:guid}/active", SetUserActive);
        platform.MapPost("/users/{id:guid}/reset-password", ResetUserPassword);
        platform.MapGet("/password-resets", ListPasswordResetRequests);
        platform.MapPost("/password-resets/{id:guid}/resolve", ResolvePasswordResetRequest);
        platform.MapPost("/password-resets/{id:guid}/reject", RejectPasswordResetRequest);
        platform.MapGet("/pricing", GetPlatformSettings);
        platform.MapPost("/pricing", UpdatePlatformSettings);
        platform.MapPut("/pricing", UpdatePlatformSettings);
        platform.MapGet("/settings", GetPlatformSettings);
        platform.MapPost("/settings", UpdatePlatformSettings);
        platform.MapPut("/settings", UpdatePlatformSettings);
        platform.MapGet("/business-requests", ListBusinessRequests);
        platform.MapPost("/business-requests/{id:guid}/approve", ApproveBusinessRequest);
        platform.MapPost("/business-requests/{id:guid}/reject", RejectBusinessRequest);
        platform.MapPost("/branches/{id:guid}/approve", ApproveBranch);
        platform.MapGet("/contact-messages", ListContactMessages);
        platform.MapPut("/contact-messages/{id:guid}/read", MarkContactMessageRead);
        platform.MapPost("/contact-messages/read-all", MarkAllContactMessagesRead);
        platform.MapPut("/contact-messages/{id:guid}/reply", ReplyContactMessage);
        platform.MapDelete("/contact-messages/{id:guid}", DeleteContactMessage);
        platform.MapGet("/announcements", ListAnnouncements);
        platform.MapGet("/announcement-targets", ListAnnouncementTargets);
        platform.MapPost("/announcements", CreateAnnouncement);
        platform.MapDelete("/announcements/{id:guid}", DeleteAnnouncement);
        platform.MapGet("/releases", ListReleases);
        platform.MapPost("/releases", CreateRelease);
        platform.MapPut("/releases/{id:guid}", UpdateRelease);
        platform.MapDelete("/releases/{id:guid}", DeleteRelease);
        return root;
    }

    private static IResult Missing() => ApiResults.Error("not_found", "The requested record was not found.", StatusCodes.Status404NotFound);
    private static IResult Denied() => ApiResults.Error("forbidden", "You do not have permission for this operation.", StatusCodes.Status403Forbidden);
    private static IResult Invalid(string message) => ApiResults.Error("validation_failed", message);
    private static IResult Conflict(string message) => ApiResults.Error("conflict", message, StatusCodes.Status409Conflict);

    private static async Task<IResult?> EnsureActivePlanForBusinessAsync(AppDbContext db, ApiScope scope, Guid businessId, CancellationToken ct)
    {
        if (scope.IsPlatform) return null;
        var biz = await db.Businesses.IgnoreQueryFilters().AsNoTracking()
            .Where(b => b.Id == businessId)
            .Select(b => new { b.PlanExpiresAt })
            .FirstOrDefaultAsync(ct);
        if (biz is not null && biz.PlanExpiresAt.HasValue && biz.PlanExpiresAt.Value < DateTimeOffset.UtcNow)
            return ApiResults.Error("plan_expired", "اشتراک کسب‌وکار منقضی شده است؛ لطفاً ابتدا اشتراک را تمدید کنید.", StatusCodes.Status403Forbidden);
        return null;
    }

    private static async Task<IResult?> EnsureActivePlanForBranchAsync(AppDbContext db, ApiScope scope, Guid branchId, CancellationToken ct)
    {
        if (scope.IsPlatform) return null;
        var info = await db.Branches.IgnoreQueryFilters().AsNoTracking()
            .Where(b => b.Id == branchId)
            .Select(b => new { BranchExpires = b.PlanExpiresAt, BusinessExpires = b.Business.PlanExpiresAt })
            .FirstOrDefaultAsync(ct);
        var now = DateTimeOffset.UtcNow;
        if (info is not null && ((info.BusinessExpires.HasValue && info.BusinessExpires.Value < now) || (info.BranchExpires.HasValue && info.BranchExpires.Value < now)))
            return ApiResults.Error("plan_expired", "اشتراک کسب‌وکار یا شعبه منقضی شده است؛ لطفاً ابتدا اشتراک را تمدید کنید.", StatusCodes.Status403Forbidden);
        return null;
    }
    private static bool Text(string? value, int max, bool required = false) =>
        (value?.Trim().Length ?? 0) <= max && (!required || !string.IsNullOrWhiteSpace(value));
    private static string Clean(string? value) => value?.Trim() ?? "";
    private static bool StrictEnum<T>(string? value, out T parsed) where T : struct, Enum =>
        Enum.TryParse(value, true, out parsed) && Enum.IsDefined(parsed) && !int.TryParse(value, out _);

    private static bool ValidGlobalRoles(string[]? roles) => roles is { Length: > 0 and <= 2 } &&
        roles.All(r => r is AppRoles.Customer or AppRoles.PlatformAdmin);

    private static bool HasOtherActivePlatformAdmin(IEnumerable<AppUser> administrators, Guid targetId, DateTimeOffset now) =>
        administrators.Any(u => u.Id != targetId && (!u.LockoutEnabled || u.LockoutEnd == null || u.LockoutEnd <= now));

    private static IQueryable<BranchMembership> OtherOwners(AppDbContext db, Guid branchId, Guid membershipId) =>
        db.BranchMemberships.IgnoreQueryFilters().Where(m => m.DeletedAt == null && m.BranchId == branchId &&
            m.Id != membershipId && m.Role.Contains(AppRoles.Owner));

    // Membership, derived Identity roles and last-owner/admin checks must commit as
    // one operation. Serializable snapshots prevent two owners removing each other.
    private static async Task<IResult> Atomic(AppDbContext db, Func<Task<IResult>> operation, CancellationToken ct)
    {
        try
        {
            await using var transaction = await db.Database.BeginTransactionAsync(System.Data.IsolationLevel.Serializable, ct);
            var result = await operation();
            if (result is IStatusCodeHttpResult { StatusCode: >= 400 }) return result;
            await transaction.CommitAsync(ct);
            return result;
        }
        catch (InvalidOperationException ex) { return Conflict(ex.Message); }
        catch (DbUpdateConcurrencyException) { return Conflict("The record changed concurrently. Refresh and try again."); }
        catch (DbUpdateException ex) when (ex.InnerException is Npgsql.PostgresException { SqlState: "40001" or "23505" })
        { return Conflict("The records changed concurrently or the identifier already exists. Refresh and try again."); }
        catch (Npgsql.PostgresException ex) when (ex.SqlState == "40001")
        { return Conflict("The records changed concurrently. Refresh and try again."); }
    }

    private static async Task<IResult> Page<T>(IQueryable<T> query, int page, int pageSize, CancellationToken ct)
    {
        if (page < 1 || page > 100000 || pageSize < 1)
            return Invalid("page must be positive and pageSize must be at least 1.");
        pageSize = Math.Min(pageSize, 1000);
        var total = await query.CountAsync(ct);
        var items = await query.Skip((page - 1) * pageSize).Take(pageSize).ToListAsync(ct);
        return Results.Ok(new ApiPage<T>(items, page, pageSize, total));
    }

    private static async Task<IResult> Dashboard(AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var appointments = scope.Appointments();
        var now = DateTimeOffset.UtcNow;
        return Results.Ok(new
        {
            businesses = await scope.Businesses().CountAsync(ct),
            branches = await scope.Branches().CountAsync(ct),
            appointments = await appointments.CountAsync(ct),
            pending = await appointments.CountAsync(a => a.Status == AppointmentStatus.Pending, ct),
            upcoming = await appointments.CountAsync(a => (a.Status == AppointmentStatus.Pending || a.Status == AppointmentStatus.Confirmed) && a.EndsAt >= now, ct),
            completed = await appointments.CountAsync(a => a.Status == AppointmentStatus.Completed, ct),
            revenue = await appointments.Where(a => a.Status == AppointmentStatus.Completed).SumAsync(a => a.FinalPrice, ct),
            pendingReviews = await scope.Reviews().CountAsync(r => r.DeletedAt == null && r.Status == ReviewStatus.Pending, ct),
        });
    }

    private static async Task<IResult> Analytics(
        AppDbContext db,
        ApiScope scope,
        CancellationToken ct,
        Guid? businessId = null,
        Guid? branchId = null,
        Guid? resourceId = null,
        DateTimeOffset? from = null,
        DateTimeOffset? to = null)
    {
        var query = scope.Appointments()
            .Include(a => a.Branch).ThenInclude(b => b.Business)
            .Include(a => a.Resource)
            .AsNoTracking();

        if (businessId.HasValue) query = query.Where(a => a.Branch.BusinessId == businessId.Value);
        if (branchId.HasValue) query = query.Where(a => a.BranchId == branchId.Value);
        if (resourceId.HasValue) query = query.Where(a => a.ResourceId == resourceId.Value);
        if (from.HasValue) query = query.Where(a => a.StartsAt >= from.Value);
        if (to.HasValue) query = query.Where(a => a.StartsAt <= to.Value);

        var appts = await query.ToListAsync(ct);

        var total = appts.Count;
        var completed = appts.Where(a => a.Status == AppointmentStatus.Completed).ToList();
        var pending = appts.Count(a => a.Status == AppointmentStatus.Pending);
        var confirmed = appts.Count(a => a.Status == AppointmentStatus.Confirmed);
        var cancelled = appts.Count(a => a.Status == AppointmentStatus.Cancelled);
        var noShow = appts.Count(a => a.Status == AppointmentStatus.NoShow);

        var totalRevenue = completed.Sum(a => a.FinalPrice);
        var totalWorkMinutes = (long)completed.Sum(a => Math.Max(0, (a.EndsAt - a.StartsAt).TotalMinutes));

        // Group by Business
        var byBusiness = appts
            .GroupBy(a => new { Id = a.Branch.BusinessId, Name = a.Branch.Business?.Name ?? "نامشخص" })
            .Select(g => new
            {
                id = g.Key.Id,
                name = g.Key.Name,
                totalAppointments = g.Count(),
                completedAppointments = g.Count(a => a.Status == AppointmentStatus.Completed),
                revenue = g.Where(a => a.Status == AppointmentStatus.Completed).Sum(a => a.FinalPrice),
                workMinutes = (long)g.Where(a => a.Status == AppointmentStatus.Completed).Sum(a => Math.Max(0, (a.EndsAt - a.StartsAt).TotalMinutes))
            })
            .OrderByDescending(x => x.revenue)
            .ToList();

        // Group by Branch
        var byBranch = appts
            .GroupBy(a => new { Id = a.BranchId, Name = a.Branch?.Name ?? "نامشخص", BusinessName = a.Branch?.Business?.Name ?? "" })
            .Select(g => new
            {
                id = g.Key.Id,
                name = g.Key.Name,
                businessName = g.Key.BusinessName,
                totalAppointments = g.Count(),
                completedAppointments = g.Count(a => a.Status == AppointmentStatus.Completed),
                revenue = g.Where(a => a.Status == AppointmentStatus.Completed).Sum(a => a.FinalPrice),
                workMinutes = (long)g.Where(a => a.Status == AppointmentStatus.Completed).Sum(a => Math.Max(0, (a.EndsAt - a.StartsAt).TotalMinutes))
            })
            .OrderByDescending(x => x.revenue)
            .ToList();

        // Group by Resource (Staff)
        var byStaff = appts
            .Where(a => a.Resource != null)
            .GroupBy(a => new { Id = a.ResourceId!.Value, Name = a.Resource?.Name ?? "نامشخص", BranchName = a.Branch?.Name ?? "" })
            .Select(g => new
            {
                id = g.Key.Id,
                name = g.Key.Name,
                branchName = g.Key.BranchName,
                totalAppointments = g.Count(),
                completedAppointments = g.Count(a => a.Status == AppointmentStatus.Completed),
                revenue = g.Where(a => a.Status == AppointmentStatus.Completed).Sum(a => a.FinalPrice),
                workMinutes = (long)g.Where(a => a.Status == AppointmentStatus.Completed).Sum(a => Math.Max(0, (a.EndsAt - a.StartsAt).TotalMinutes))
            })
            .OrderByDescending(x => x.revenue)
            .ToList();

        // Daily trend (last 14 days or by date)
        var now = DateTimeOffset.UtcNow;
        var startTrend = from ?? now.AddDays(-13);
        var endTrend = to ?? now;
        var trend = appts
            .Where(a => a.StartsAt >= startTrend && a.StartsAt <= endTrend)
            .GroupBy(a => a.StartsAt.Date)
            .Select(g => new
            {
                date = g.Key.ToString("yyyy-MM-dd"),
                total = g.Count(),
                completed = g.Count(a => a.Status == AppointmentStatus.Completed),
                revenue = g.Where(a => a.Status == AppointmentStatus.Completed).Sum(a => a.FinalPrice),
                workMinutes = (long)g.Where(a => a.Status == AppointmentStatus.Completed).Sum(a => Math.Max(0, (a.EndsAt - a.StartsAt).TotalMinutes))
            })
            .OrderBy(x => x.date)
            .ToList();

        return Results.Ok(new
        {
            totalAppointments = total,
            completedAppointments = completed.Count,
            pendingAppointments = pending,
            confirmedAppointments = confirmed,
            cancelledAppointments = cancelled,
            noShowAppointments = noShow,
            totalRevenue,
            totalWorkMinutes,
            totalWorkHours = Math.Round(totalWorkMinutes / 60.0, 1),
            byBusiness,
            byBranch,
            byStaff,
            trend
        });
    }

    private static async Task<IResult> ManagementContext(AppDbContext db, ApiScope scope, HttpContext http, CancellationToken ct)
    {
        var memberships = await db.BranchMemberships.Where(m => m.UserId == scope.UserId && m.Branch.DeletedAt == null && m.Branch.Business.DeletedAt == null)
            .OrderBy(m => m.Branch.Name).Select(m => new ManagementContextMembership(m.BranchId, m.Branch.BusinessId, m.Branch.Name, m.Role,
                m.Role.Contains(AppRoles.Owner) || m.Role.Contains(AppRoles.Manager),
                m.Role.Contains(AppRoles.Owner) || m.Role.Contains(AppRoles.Manager) || m.Role.Contains(AppRoles.Staff))).ToListAsync(ct);
        return Results.Ok(new
        {
            userId = scope.UserId,
            roles = AppRoles.All.Where(http.User.IsInRole).ToArray(),
            isPlatformAdmin = scope.IsPlatform,
            canManageBusiness = scope.IsPlatform || memberships.Any(m => m.CanManageBusiness),
            canManageAppointments = scope.IsPlatform || memberships.Any(m => m.CanManageAppointments),
            memberships,
        });
    }

    private static async Task<IResult> LookupAccount(string email, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!scope.IsPlatform && !await scope.Branches(true).AnyAsync(ct)) return Denied();
        if (!Text(email, 256, true) || !new System.ComponentModel.DataAnnotations.EmailAddressAttribute().IsValid(email)) return Invalid("Provide an exact valid email address.");
        var normalized = Clean(email).ToUpperInvariant();
        var items = await db.Users.Where(u => u.NormalizedEmail == normalized).Select(u => new ManagementAccountDto(u.Id, u.DisplayName, u.Email)).ToListAsync(ct);
        return Results.Ok(new ApiPage<ManagementAccountDto>(items, 1, 1, items.Count));
    }

    private static IQueryable<ManagementBusinessDto> BusinessDtos(IQueryable<Business> query) => query.Select(x =>
        new ManagementBusinessDto(
            x.Id,
            x.Name,
            x.Slug,
            x.Category,
            x.City,
            x.Description,
            x.RequiresApproval,
            x.DeletedAt == null,
            x.Branches.Where(b => b.DeletedAt == null).OrderBy(b => b.CreatedAt).ThenBy(b => b.Id).Select(b => (Guid?)b.Id).FirstOrDefault(),
            x.CancellationNoticeMinutes,
            x.AvatarData != null ? $"/media/business/{x.Id}/avatar" : null,
            x.HeaderData != null ? $"/media/business/{x.Id}/header" : null,
            x.DepositPercentage,
            x.DepositCardNumber,
            x.DepositIban,
            x.DepositAccountHolder,
            x.Telegram,
            x.Instagram,
            x.WhatsApp,
            x.Eitaa,
            x.Bale,
            x.Rubika,
            x.LinkedIn,
            x.Twitter,
            x.Aparat,
            x.Website,
            x.PlanType,
            x.PlanStartedAt,
            x.PlanExpiresAt,
            x.DaysUntilPlanExpiration,
            x.IsPlanExpired,
            x.Branches.Count(b => b.DeletedAt == null && b.IsActive),
            x.MaxAdvanceDays));

    private static ManagementBusinessDto BusinessDto(Business x) => new(
        x.Id,
        x.Name,
        x.Slug,
        x.Category,
        x.City,
        x.Description,
        x.RequiresApproval,
        x.DeletedAt == null,
        x.Branches.Where(b => b.DeletedAt == null).OrderBy(b => b.CreatedAt).ThenBy(b => b.Id).Select(b => (Guid?)b.Id).FirstOrDefault(),
        x.CancellationNoticeMinutes,
        x.AvatarData != null ? $"/media/business/{x.Id}/avatar" : null,
        x.HeaderData != null ? $"/media/business/{x.Id}/header" : null,
        x.DepositPercentage,
        x.DepositCardNumber,
        x.DepositIban,
        x.DepositAccountHolder,
        x.Telegram,
        x.Instagram,
        x.WhatsApp,
        x.Eitaa,
        x.Bale,
        x.Rubika,
        x.LinkedIn,
        x.Twitter,
        x.Aparat,
        x.Website,
        x.PlanType,
        x.PlanStartedAt,
        x.PlanExpiresAt,
        x.DaysUntilPlanExpiration,
        x.IsPlanExpired,
        x.Branches.Count(b => b.DeletedAt == null && b.IsActive),
        x.MaxAdvanceDays);

    private static Task<IResult> ListBusinesses(ApiScope scope, CancellationToken ct, string? q = null, int page = 1, int pageSize = 25)
    {
        var query = scope.Businesses();
        if (!string.IsNullOrWhiteSpace(q)) query = query.Where(x => x.Name.Contains(q) || x.Slug.Contains(q) || x.City.Contains(q));
        return Page(BusinessDtos(query.OrderBy(x => x.Name).ThenBy(x => x.Id)), page, pageSize, ct);
    }

    private static async Task<IResult> GetBusiness(Guid id, ApiScope scope, CancellationToken ct)
    {
        var item = await BusinessDtos(scope.Businesses().Where(x => x.Id == id)).SingleOrDefaultAsync(ct);
        return item is null ? Missing() : Results.Ok(item);
    }

    private static Task<IResult> ListPlatformBusinesses(AppDbContext db, CancellationToken ct, string? q = null, bool includeInactive = true, int page = 1, int pageSize = 25)
    {
        var query = includeInactive ? db.Businesses.IgnoreQueryFilters() : db.Businesses;
        if (!string.IsNullOrWhiteSpace(q)) query = query.Where(x => x.Name.Contains(q) || x.Slug.Contains(q) || x.City.Contains(q));
        return Page(BusinessDtos(query.OrderBy(x => x.Name).ThenBy(x => x.Id)), page, pageSize, ct);
    }

    private static async Task<IResult> GetPlatformBusiness(Guid id, AppDbContext db, CancellationToken ct)
    {
        var item = await BusinessDtos(db.Businesses.IgnoreQueryFilters().Where(x => x.Id == id)).SingleOrDefaultAsync(ct);
        return item is null ? Missing() : Results.Ok(item);
    }

    private static bool ValidBusiness(ManagementBusinessInput input) => Text(input.Name, 200, true) && Text(input.Slug, 100) &&
        Text(input.Category, 100, true) && Text(input.City, 100, true) && Text(input.Description, 5000) &&
        Text(input.FirstBranchName, 200) && Text(input.FirstBranchAddress, 1000) && WeeklySchedule.Validate(input.FirstBranchWeeklyHours) == null && CancellationPolicy.IsValid(input.CancellationNoticeMinutes) && BookingPolicy.IsValidAdvanceDays(input.MaxAdvanceDays) && (string.IsNullOrWhiteSpace(input.Slug) || Regex.IsMatch(input.Slug.Trim(), "^[a-z0-9]+(-[a-z0-9]+)*$"));

    private static void ApplyBusiness(Business x, ManagementBusinessInput input, string slug, bool isPlatform = false)
    {
        x.Name = Clean(input.Name);
        x.Slug = slug;
        x.Category = Clean(input.Category);
        x.City = Clean(input.City);
        x.CancellationNoticeMinutes = input.CancellationNoticeMinutes ?? x.CancellationNoticeMinutes;
        x.MaxAdvanceDays = input.MaxAdvanceDays ?? x.MaxAdvanceDays;
        x.Description = Clean(input.Description);
        x.RequiresApproval = input.RequiresApproval;
        if (input.DepositPercentage is not null) x.DepositPercentage = input.DepositPercentage;
        if (input.DepositCardNumber is not null) x.DepositCardNumber = string.IsNullOrWhiteSpace(input.DepositCardNumber) ? null : input.DepositCardNumber.Trim();
        if (input.DepositIban is not null) x.DepositIban = string.IsNullOrWhiteSpace(input.DepositIban) ? null : input.DepositIban.Trim();
        if (input.DepositAccountHolder is not null) x.DepositAccountHolder = string.IsNullOrWhiteSpace(input.DepositAccountHolder) ? null : input.DepositAccountHolder.Trim();
        if (input.AvatarBase64 is not null)
        {
            if (string.IsNullOrWhiteSpace(input.AvatarBase64)) { x.AvatarData = null; x.AvatarContentType = null; }
            else { try { x.AvatarData = Convert.FromBase64String(input.AvatarBase64); x.AvatarContentType = "image/jpeg"; } catch { } }
        }
        if (input.HeaderBase64 is not null)
        {
            if (string.IsNullOrWhiteSpace(input.HeaderBase64)) { x.HeaderData = null; x.HeaderContentType = null; }
            else { try { x.HeaderData = Convert.FromBase64String(input.HeaderBase64); x.HeaderContentType = "image/jpeg"; } catch { } }
        }
        if (input.Telegram is not null) x.Telegram = string.IsNullOrWhiteSpace(input.Telegram) ? null : input.Telegram.Trim();
        if (input.Instagram is not null) x.Instagram = string.IsNullOrWhiteSpace(input.Instagram) ? null : input.Instagram.Trim();
        if (input.WhatsApp is not null) x.WhatsApp = string.IsNullOrWhiteSpace(input.WhatsApp) ? null : input.WhatsApp.Trim();
        if (input.Eitaa is not null) x.Eitaa = string.IsNullOrWhiteSpace(input.Eitaa) ? null : input.Eitaa.Trim();
        if (input.Bale is not null) x.Bale = string.IsNullOrWhiteSpace(input.Bale) ? null : input.Bale.Trim();
        if (input.Rubika is not null) x.Rubika = string.IsNullOrWhiteSpace(input.Rubika) ? null : input.Rubika.Trim();
        if (input.LinkedIn is not null) x.LinkedIn = string.IsNullOrWhiteSpace(input.LinkedIn) ? null : input.LinkedIn.Trim();
        if (input.Twitter is not null) x.Twitter = string.IsNullOrWhiteSpace(input.Twitter) ? null : input.Twitter.Trim();
        if (input.Aparat is not null) x.Aparat = string.IsNullOrWhiteSpace(input.Aparat) ? null : input.Aparat.Trim();
        if (input.Website is not null) x.Website = string.IsNullOrWhiteSpace(input.Website) ? null : input.Website.Trim();
        if (isPlatform)
        {
            if (!string.IsNullOrWhiteSpace(input.PlanType))
            {
                x.PlanType = input.PlanType.Trim();
                x.PlanStartedAt ??= DateTimeOffset.UtcNow;
            }
            if (input.PlanExpiresAt.HasValue)
            {
                x.PlanExpiresAt = input.PlanExpiresAt.Value;
                x.PlanStartedAt ??= DateTimeOffset.UtcNow;
            }
        }
        x.UpdatedAt = DateTimeOffset.UtcNow;
    }

    private static async Task<IResult> CreateBusiness(ManagementBusinessInput input, AppDbContext db, UserManager<AppUser> users, CancellationToken ct)
    {
        return await Atomic(db, async () =>
        {
            if (!ValidBusiness(input)) return Invalid("Provide a name, category, city and a valid lowercase URL slug.");
            var slug = string.IsNullOrWhiteSpace(input.Slug) ? "biz-" + Guid.NewGuid().ToString("N")[..12] : Clean(input.Slug);
            if (await db.Businesses.IgnoreQueryFilters().AnyAsync(x => x.Slug == slug, ct)) return Conflict("The slug is already in use.");
            AppUser? owner = null;
            if (input.OwnerId is Guid ownerId)
            {
                owner = await users.FindByIdAsync(ownerId.ToString());
                if (owner is null || (owner.LockoutEnabled && owner.LockoutEnd > DateTimeOffset.UtcNow)) return Invalid("The owner account does not exist.");
            }
            var business = new Business { Name = Clean(input.Name) };
            ApplyBusiness(business, input, slug, isPlatform: true);
            var branch = new Branch { Business = business, BusinessId = business.Id, Name = string.IsNullOrWhiteSpace(input.FirstBranchName) ? "شعبه مرکزی" : Clean(input.FirstBranchName), Address = Clean(input.FirstBranchAddress), OpenHour = 8, CloseHour = 20, PlanType = business.PlanType, PlanStartedAt = business.PlanStartedAt, PlanExpiresAt = business.PlanExpiresAt };
            WeeklySchedule.Replace(branch, input.FirstBranchWeeklyHours ?? WeeklySchedule.Default());
            db.Businesses.Add(business); db.Branches.Add(branch);
            if (owner is not null) db.BranchMemberships.Add(new BranchMembership { Branch = branch, UserId = owner.Id, Role = AppRoles.Owner });
            await db.SaveChangesAsync(ct);
            if (owner is not null) await TeamRoleSync.SyncAsync(users, db, owner);
            return Results.Created($"/api/v1/platform/businesses/{business.Id}", BusinessDto(business));
        }, ct);
    }

    private static async Task<IResult> UpdateBusiness(Guid id, ManagementBusinessInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!await scope.CanManageBusiness(id)) return Missing();
        if (await EnsureActivePlanForBusinessAsync(db, scope, id, ct) is { } planErr) return planErr;
        if (input.FirstBranchWeeklyHours is not null || input.FirstBranchAddress is not null)
        {
            var branchId = await db.Branches.Where(b => b.BusinessId == id).OrderBy(b => b.CreatedAt).ThenBy(b => b.Id).Select(b => (Guid?)b.Id).FirstOrDefaultAsync(ct);
            if (branchId is Guid first && !await scope.Branches(true).AnyAsync(b => b.Id == first, ct)) return Missing();
        }
        return await SaveBusiness(id, input, db, false, ct);
    }

    private static Task<IResult> UpdatePlatformBusiness(Guid id, ManagementBusinessInput input, AppDbContext db, CancellationToken ct) => SaveBusiness(id, input, db, true, ct);

    private static string? NormalizePlanType(string? planType) => planType?.Trim() switch
    {
        "Trial7Days" => "Trial7Days",
        "Monthly" => "Monthly",
        "Quarterly" or "3Months" => "Quarterly",
        "SemiAnnual" or "6Months" => "SemiAnnual",
        "Annual" or "12Months" => "Annual",
        _ => null
    };

    private static DateTimeOffset AddPlanDuration(DateTimeOffset start, string? planType) => planType switch
    {
        "Trial7Days" => start.AddDays(7),
        "Quarterly" => start.AddMonths(3),
        "SemiAnnual" => start.AddMonths(6),
        "Annual" => start.AddMonths(12),
        _ => start.AddMonths(1)
    };

    private static async Task<IResult> AdjustBusinessPlan(Guid id, PlatformPlanAdjustInput input, AppDbContext db, CancellationToken ct)
    {
        var business = await db.Businesses.IgnoreQueryFilters()
            .Include(b => b.Branches)
            .FirstOrDefaultAsync(b => b.Id == id, ct);
        if (business is null) return Missing();

        string? normalizedPlan = null;
        if (!string.IsNullOrWhiteSpace(input.PlanType))
        {
            normalizedPlan = NormalizePlanType(input.PlanType);
            if (normalizedPlan is null) return Invalid("نوع پلن انتخاب‌شده نامعتبر است.");
            business.PlanType = normalizedPlan;
        }

        var now = DateTimeOffset.UtcNow;
        var mode = (input.Mode ?? "set").Trim().ToLowerInvariant();
        if (input.PlanStartedAt.HasValue)
        {
            business.PlanStartedAt = input.PlanStartedAt.Value;
        }

        switch (mode)
        {
            case "set":
                if (input.PlanExpiresAt.HasValue)
                {
                    business.PlanExpiresAt = input.PlanExpiresAt.Value;
                }
                else if (normalizedPlan is null && !input.PlanStartedAt.HasValue)
                {
                    return Invalid("تاریخ پایان اشتراک یا نوع پلن باید مشخص شود.");
                }
                business.PlanStartedAt ??= now;
                break;

            case "from_now":
                business.PlanStartedAt = input.PlanStartedAt ?? now;
                business.PlanExpiresAt = AddPlanDuration(business.PlanStartedAt.Value, business.PlanType);
                break;

            case "from_start":
                var start = input.PlanStartedAt ?? business.PlanStartedAt ?? now;
                business.PlanStartedAt = start;
                business.PlanExpiresAt = AddPlanDuration(start, business.PlanType);
                break;

            case "adjust":
                if (input.DeltaMonths is < -120 or > 120 || input.DeltaDays is < -3650 or > 3650)
                    return Invalid("مقدار تغییر دوره خارج از بازه مجاز است.");
                business.PlanStartedAt ??= now;
                var baseDate = business.PlanExpiresAt ?? now;
                business.PlanExpiresAt = baseDate.AddMonths(input.DeltaMonths).AddDays(input.DeltaDays);
                break;

            default:
                return Invalid("حالت اصلاح پلن نامعتبر است.");
        }

        business.UpdatedAt = now;
        foreach (var br in business.Branches.Where(b => b.DeletedAt == null))
        {
            br.PlanType = business.PlanType;
            br.PlanStartedAt = business.PlanStartedAt;
            br.PlanExpiresAt = business.PlanExpiresAt;
            br.UpdatedAt = now;
        }

        await db.SaveChangesAsync(ct);
        return Results.Ok(BusinessDto(business));
    }

    private static async Task<IResult> SaveBusiness(Guid id, ManagementBusinessInput input, AppDbContext db, bool archived, CancellationToken ct)
    {
        if (!ValidBusiness(input)) return Invalid("Provide a name, category, city and a valid lowercase URL slug.");
        var item = await (archived ? db.Businesses.IgnoreQueryFilters() : db.Businesses).SingleOrDefaultAsync(x => x.Id == id, ct);
        if (item is null) return Missing();
        var slug = string.IsNullOrWhiteSpace(input.Slug) ? item.Slug : Clean(input.Slug);
        if (await db.Businesses.IgnoreQueryFilters().AnyAsync(x => x.Slug == slug && x.Id != id, ct)) return Conflict("The slug is already in use.");
        if (input.FirstBranchWeeklyHours is not null || input.FirstBranchAddress is not null)
        {
            var branch = await db.Branches.IgnoreQueryFilters().Include(x => x.AvailabilityRules)
                .Where(x => x.BusinessId == id && x.DeletedAt == null).OrderBy(x => x.CreatedAt).ThenBy(x => x.Id).FirstOrDefaultAsync(ct);
            if (branch is null)
            {
                branch = new Branch { Business = item, BusinessId = item.Id, Name = "شعبه مرکزی", OpenHour = 8, CloseHour = 20 };
                db.Branches.Add(branch);
            }
            branch.Business = item;
            branch.Name = string.IsNullOrWhiteSpace(input.FirstBranchName) ? "شعبه مرکزی" : Clean(input.FirstBranchName);
            if (input.FirstBranchAddress is not null) branch.Address = Clean(input.FirstBranchAddress);
            if (input.FirstBranchWeeklyHours is not null) WeeklySchedule.Replace(branch, input.FirstBranchWeeklyHours, r => db.AvailabilityRules.Add(r));
        }
        ApplyBusiness(item, input, slug, isPlatform: archived);
        if (archived && (!string.IsNullOrWhiteSpace(input.PlanType) || input.PlanExpiresAt.HasValue))
        {
            var bizBranches = await db.Branches.IgnoreQueryFilters()
                .Where(b => b.BusinessId == item.Id && b.DeletedAt == null)
                .ToListAsync(ct);
            foreach (var b in bizBranches)
            {
                if (!string.IsNullOrWhiteSpace(input.PlanType)) b.PlanType = item.PlanType;
                if (input.PlanExpiresAt.HasValue) b.PlanExpiresAt = item.PlanExpiresAt;
                b.PlanStartedAt ??= item.PlanStartedAt;
                b.UpdatedAt = DateTimeOffset.UtcNow;
            }
        }
        await db.SaveChangesAsync(ct); return Results.Ok(BusinessDto(item));
    }

    private static async Task<IResult> SetBusinessActive(Guid id, ManagementActiveInput input, AppDbContext db, CancellationToken ct)
    {
        var item = await db.Businesses.IgnoreQueryFilters().SingleOrDefaultAsync(x => x.Id == id, ct);
        if (item is null) return Missing();
        var now = DateTimeOffset.UtcNow;
        if (!input.Active && await db.Appointments.IgnoreQueryFilters().AnyAsync(a => a.DeletedAt == null && a.Branch.BusinessId == id &&
            (a.Status == AppointmentStatus.Pending || a.Status == AppointmentStatus.Confirmed) && a.EndsAt >= now, ct))
            return Conflict("Cancel or complete upcoming appointments before disabling this business.");
        item.DeletedAt = input.Active ? null : now; item.UpdatedAt = now; await db.SaveChangesAsync(ct);
        return Results.Ok(BusinessDto(item));
    }

    private static Task<IResult> DeleteBusiness(Guid id, AppDbContext db, UserManager<AppUser> users, CancellationToken ct) =>
        Atomic(db, async () =>
        {
            var deleted = await BusinessDeletionService.DeletePermanentlyAsync(db, users, id, ct);
            return deleted ? Results.NoContent() : Missing();
        }, ct);

    // IgnoreQueryFilters is bounded by active parents and current, non-deleted memberships.
    // This permits a manager to reactivate their branch without exposing another tenant.
    private static IQueryable<Branch> StoredBranches(AppDbContext db, ApiScope scope, bool managed = false) =>
        db.Branches.IgnoreQueryFilters().Where(b => b.Business.DeletedAt == null && (scope.IsPlatform ||
            db.BranchMemberships.IgnoreQueryFilters().Any(m => m.DeletedAt == null && m.BranchId == b.Id && m.UserId == scope.UserId &&
                ((m.Role.Contains(AppRoles.Owner) || m.Role.Contains(AppRoles.Manager)) || (!managed && m.Role.Contains(AppRoles.Staff))))));

    private static IQueryable<ManagementBranchDto> BranchDtos(IQueryable<Branch> query) => query.Select(x =>
        new ManagementBranchDto(x.Id, x.BusinessId, x.Name, x.Address, x.TimeZoneId, x.OpenHour, x.CloseHour, x.DeletedAt == null,
            x.AvailabilityRules.Any(r => r.DeletedAt == null && r.ResourceId == null && r.EffectiveDate == null)
                ? x.AvailabilityRules.Where(r => r.DeletedAt == null && r.ResourceId == null && r.EffectiveDate == null && r.IsAvailable)
                    .Select(r => new WeeklyTimeRange { DayOfWeek = (int)r.DayOfWeek, StartsAt = r.StartsAt, EndsAt = r.EndsAt }).ToList() : null,
            x.Business.Name,
            x.IsApproved, x.CancellationNoticeMinutes,
            x.AvatarData != null ? $"/media/branch/{x.Id}/avatar" : null,
            x.HeaderData != null ? $"/media/branch/{x.Id}/header" : null,
            x.DepositPercentage, x.DepositCardNumber, x.DepositIban, x.DepositAccountHolder,
            x.Latitude, x.Longitude, x.InviteCode,
            x.Fee,
            x.ReceiptImageData != null && x.ReceiptImageData.Length > 0,
            x.ReceiptTrackingCode,
            x.ReceiptUploadedAt != null ? x.ReceiptUploadedAt.Value.ToString("O") : null,
            x.ReceiptImageData != null && x.ReceiptImageData.Length > 0 ? $"/media/branch/{x.Id}/receipt" : null,
            x.PlanType,
            x.PlanExpiresAt,
            (x.PlanExpiresAt.HasValue && x.PlanExpiresAt.Value < DateTimeOffset.UtcNow) || (x.Business != null && x.Business.PlanExpiresAt.HasValue && x.Business.PlanExpiresAt.Value < DateTimeOffset.UtcNow),
            x.Telegram,
            x.Instagram,
            x.WhatsApp,
            x.Eitaa,
            x.Bale,
            x.Rubika,
            x.LinkedIn,
            x.Twitter,
            x.Aparat,
            x.Website,
            x.Phone,
            x.MaxAdvanceDays));
    private static ManagementBranchDto BranchDto(Branch x) => new(
        x.Id, x.BusinessId, x.Name, x.Address, x.TimeZoneId, x.OpenHour, x.CloseHour, x.DeletedAt == null,
        WeeklySchedule.Read(x), x.Business != null ? x.Business.Name : null, x.IsApproved,
        x.CancellationNoticeMinutes,
        x.AvatarData != null ? $"/media/branch/{x.Id}/avatar" : null,
        x.HeaderData != null ? $"/media/branch/{x.Id}/header" : null,
        x.DepositPercentage, x.DepositCardNumber, x.DepositIban, x.DepositAccountHolder,
        x.Latitude, x.Longitude, x.InviteCode,
        x.Fee,
        x.ReceiptImageData != null && x.ReceiptImageData.Length > 0,
        x.ReceiptTrackingCode,
        x.ReceiptUploadedAt != null ? x.ReceiptUploadedAt.Value.ToString("O") : null,
        x.ReceiptImageData != null && x.ReceiptImageData.Length > 0 ? $"/media/branch/{x.Id}/receipt" : null,
        x.PlanType,
        x.PlanExpiresAt,
        x.IsPlanExpired,
        x.Telegram,
        x.Instagram,
        x.WhatsApp,
        x.Eitaa,
        x.Bale,
        x.Rubika,
        x.LinkedIn,
        x.Twitter,
        x.Aparat,
        x.Website,
        x.Phone,
        x.MaxAdvanceDays
    );

    private static Task<IResult> ListBranches(AppDbContext db, ApiScope scope, CancellationToken ct, Guid? businessId = null, string? q = null, bool includeInactive = false, int page = 1, int pageSize = 25)
    {
        var query = includeInactive ? StoredBranches(db, scope) : scope.Branches();
        if (businessId is Guid business) query = query.Where(x => x.BusinessId == business);
        if (!string.IsNullOrWhiteSpace(q)) query = query.Where(x => x.Name.Contains(q) || x.Address.Contains(q));
        return Page(BranchDtos(query.OrderBy(x => x.Name).ThenBy(x => x.Id)), page, pageSize, ct);
    }

    private static async Task<IResult> GetBranch(Guid id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await BranchDtos(StoredBranches(db, scope).Where(x => x.Id == id)).SingleOrDefaultAsync(ct);
        return item is null ? Missing() : Results.Ok(item);
    }

    private static bool ValidBranch(ManagementBranchInput input)
    {
        if (WeeklySchedule.Validate(input.WeeklyHours) is not null || !CancellationPolicy.IsValid(input.CancellationNoticeMinutes) || !BookingPolicy.IsValidAdvanceDays(input.MaxAdvanceDays)) return false;
        if (!Text(input.Name, 200, true) || !Text(input.Address, 1000) || !Text(input.TimeZoneId, 100, true) ||
            input.OpenHour is < 0 or > 23 || input.CloseHour is < 1 or > 24 || input.CloseHour <= input.OpenHour) return false;
        try { _ = TimeZoneInfo.FindSystemTimeZoneById(input.TimeZoneId); return true; }
        catch (TimeZoneNotFoundException) { return false; }
        catch (InvalidTimeZoneException) { return false; }
    }

    private static void ApplyBranch(Branch item, ManagementBranchInput input)
    {
        item.Name = Clean(input.Name); item.Address = Clean(input.Address); item.TimeZoneId = input.TimeZoneId;
        item.CancellationNoticeMinutes = input.CancellationNoticeMinutes; item.MaxAdvanceDays = input.MaxAdvanceDays; item.OpenHour = input.OpenHour; item.CloseHour = input.CloseHour;
        item.Latitude = input.Latitude; item.Longitude = input.Longitude;
        if (input.Telegram is not null) item.Telegram = string.IsNullOrWhiteSpace(input.Telegram) ? null : input.Telegram.Trim();
        if (input.Instagram is not null) item.Instagram = string.IsNullOrWhiteSpace(input.Instagram) ? null : input.Instagram.Trim();
        if (input.WhatsApp is not null) item.WhatsApp = string.IsNullOrWhiteSpace(input.WhatsApp) ? null : input.WhatsApp.Trim();
        if (input.Eitaa is not null) item.Eitaa = string.IsNullOrWhiteSpace(input.Eitaa) ? null : input.Eitaa.Trim();
        if (input.Bale is not null) item.Bale = string.IsNullOrWhiteSpace(input.Bale) ? null : input.Bale.Trim();
        if (input.Rubika is not null) item.Rubika = string.IsNullOrWhiteSpace(input.Rubika) ? null : input.Rubika.Trim();
        if (input.LinkedIn is not null) item.LinkedIn = string.IsNullOrWhiteSpace(input.LinkedIn) ? null : input.LinkedIn.Trim();
        if (input.Twitter is not null) item.Twitter = string.IsNullOrWhiteSpace(input.Twitter) ? null : input.Twitter.Trim();
        if (input.Aparat is not null) item.Aparat = string.IsNullOrWhiteSpace(input.Aparat) ? null : input.Aparat.Trim();
        if (input.Website is not null) item.Website = string.IsNullOrWhiteSpace(input.Website) ? null : input.Website.Trim();
        if (input.Phone is not null) item.Phone = string.IsNullOrWhiteSpace(input.Phone) ? null : input.Phone.Trim();
        item.UpdatedAt = DateTimeOffset.UtcNow;
    }

    private static async Task<IResult> CreateBranch(ManagementBranchInput input, AppDbContext db, ApiScope scope, UserManager<AppUser> users, CancellationToken ct)
    {
        return await Atomic(db, async () =>
        {
            if (!ValidBranch(input)) return Invalid("Provide a name, valid time zone and opening hours between 0 and 24.");
            if (!await scope.CanOwnBusiness(input.BusinessId)) return Missing();
            if (await EnsureActivePlanForBusinessAsync(db, scope, input.BusinessId, ct) is { } planErr) return planErr;
            var item = new Branch { BusinessId = input.BusinessId, Name = Clean(input.Name), IsApproved = scope.IsPlatform, InviteCode = BranchInviteCode.Generate() }; ApplyBranch(item, input); WeeklySchedule.Replace(item, input.WeeklyHours ?? WeeklySchedule.Default()); db.Branches.Add(item);
            if (!scope.IsPlatform) db.BranchMemberships.Add(new BranchMembership { Branch = item, UserId = scope.UserId, Role = AppRoles.Owner });
            await db.SaveChangesAsync(ct);
            if (!scope.IsPlatform && await users.FindByIdAsync(scope.UserId.ToString()) is { } user) await TeamRoleSync.SyncAsync(users, db, user);
            return Results.Created($"/api/v1/admin/branches/{item.Id}", BranchDto(item));
        }, ct);
    }

    private static async Task<IResult> UpdateBranch(Guid id, ManagementBranchInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!ValidBranch(input)) return Invalid("Provide a name, valid time zone and opening hours between 0 and 24.");
        var item = await StoredBranches(db, scope, true).Include(x => x.AvailabilityRules).SingleOrDefaultAsync(x => x.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBranchAsync(db, scope, id, ct) is { } planErr) return planErr;
        if (item.BusinessId != input.BusinessId) return Invalid("A branch cannot be moved to another business.");
        ApplyBranch(item, input); if (input.WeeklyHours is not null) WeeklySchedule.Replace(item, input.WeeklyHours, r => db.AvailabilityRules.Add(r)); await db.SaveChangesAsync(ct); return Results.Ok(BranchDto(item));
    }

    private static async Task<IResult> SetBranchActive(Guid id, ManagementActiveInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await StoredBranches(db, scope, true).Include(x => x.AvailabilityRules).SingleOrDefaultAsync(x => x.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBranchAsync(db, scope, id, ct) is { } planErr) return planErr;
        var now = DateTimeOffset.UtcNow;
        if (!input.Active && await db.Appointments.IgnoreQueryFilters().AnyAsync(a => a.DeletedAt == null && a.BranchId == id &&
            (a.Status == AppointmentStatus.Pending || a.Status == AppointmentStatus.Confirmed) && a.EndsAt >= now, ct))
            return Conflict("Cancel or complete upcoming appointments before disabling this branch.");
        item.DeletedAt = input.Active ? null : now; item.UpdatedAt = now; await db.SaveChangesAsync(ct); return Results.Ok(BranchDto(item));
    }
    private static Task<IResult> DeleteBranch(Guid id, AppDbContext db, ApiScope scope, CancellationToken ct) => SetBranchActive(id, new(false), db, scope, ct);

    private static IQueryable<Resource> ScopedResources(AppDbContext db, ApiScope scope, bool managed = false, bool includeInactive = false) =>
        (includeInactive ? db.Resources.IgnoreQueryFilters() : db.Resources).Where(x => x.Branch.DeletedAt == null && x.Branch.Business.DeletedAt == null && scope.Branches(managed).Any(b => b.Id == x.BranchId));
    private static IQueryable<ManagementResourceDto> ResourceDtos(IQueryable<Resource> query) => query.Select(x =>
        new ManagementResourceDto(x.Id, x.BranchId, x.Name, x.Kind, x.UserId, x.DeletedAt == null));
    private static ManagementResourceDto ResourceDto(Resource x) => new(x.Id, x.BranchId, x.Name, x.Kind, x.UserId, x.DeletedAt == null);

    private static Task<IResult> ListResources(AppDbContext db, ApiScope scope, CancellationToken ct, Guid? branchId = null, Guid? businessId = null, bool includeInactive = false, int page = 1, int pageSize = 25)
    {
        var query = ScopedResources(db, scope, includeInactive: includeInactive);
        if (branchId is Guid branch) query = query.Where(x => x.BranchId == branch);
        if (businessId is Guid business) query = query.Where(x => x.Branch.BusinessId == business);
        return Page(ResourceDtos(query.OrderBy(x => x.Name).ThenBy(x => x.Id)), page, pageSize, ct);
    }

    private static async Task<IResult> GetResource(Guid id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await ResourceDtos(ScopedResources(db, scope).Where(x => x.Id == id)).SingleOrDefaultAsync(ct);
        return item is null ? Missing() : Results.Ok(item);
    }

    private static async Task<IResult?> ValidateResource(ManagementResourceInput input, Guid? id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!Text(input.Name, 200, true) || input.Kind is not ("staff" or "room" or "equipment") ||
            (input.Kind == "staff" && input.UserId is null) || (input.Kind != "staff" && input.UserId is not null))
            return Invalid("Provide a name and kind (staff, room or equipment); staff must reference a branch member.");
        if (!await scope.CanManageBranch(input.BranchId)) return Missing();
        if (input.UserId is Guid userId)
        {
            if (!await db.BranchMemberships.AnyAsync(m => m.BranchId == input.BranchId && m.UserId == userId &&
                (m.Role.Contains(AppRoles.Owner) || m.Role.Contains(AppRoles.Manager) || m.Role.Contains(AppRoles.Staff)) &&
                (!m.User.LockoutEnabled || m.User.LockoutEnd == null || m.User.LockoutEnd <= DateTimeOffset.UtcNow), ct))
                return Invalid("The staff account must be a member of the same branch.");
            if (await db.Resources.AnyAsync(r => r.Id != id && r.BranchId == input.BranchId && r.UserId == userId, ct))
                return Conflict("The member already has a resource in this branch.");
        }
        return null;
    }

    private static async Task<IResult> CreateResource(ManagementResourceInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (await EnsureActivePlanForBranchAsync(db, scope, input.BranchId, ct) is { } planErr) return planErr;
        if (await ValidateResource(input, null, db, scope, ct) is { } error) return error;
        var item = new Resource { BranchId = input.BranchId, Name = Clean(input.Name), Kind = input.Kind, UserId = input.UserId };
        db.Resources.Add(item); await db.SaveChangesAsync(ct);
        return Results.Created($"/api/v1/admin/resources/{item.Id}", ResourceDto(item));
    }

    private static async Task<IResult> UpdateResource(Guid id, ManagementResourceInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await ScopedResources(db, scope, true).SingleOrDefaultAsync(x => x.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBranchAsync(db, scope, item.BranchId, ct) is { } planErr) return planErr;
        if (input.BranchId != item.BranchId) return Invalid("A resource cannot be moved to another branch.");
        if (await ValidateResource(input, id, db, scope, ct) is { } error) return error;
        var now = DateTimeOffset.UtcNow;
        if ((item.UserId != input.UserId || item.Kind != input.Kind) && await db.Appointments.AnyAsync(a => a.ResourceId == id &&
            (a.Status == AppointmentStatus.Pending || a.Status == AppointmentStatus.Confirmed) && a.EndsAt >= now, ct))
            return Conflict("Cancel or complete this resource's upcoming appointments before changing its account or kind.");
        item.Name = Clean(input.Name); item.Kind = input.Kind; item.UserId = input.UserId; item.UpdatedAt = now;
        await db.SaveChangesAsync(ct); return Results.Ok(ResourceDto(item));
    }

    private static async Task<IResult> DeleteResource(Guid id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await ScopedResources(db, scope, true).SingleOrDefaultAsync(x => x.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBranchAsync(db, scope, item.BranchId, ct) is { } planErr) return planErr;
        var now = DateTimeOffset.UtcNow;
        if (await db.Appointments.AnyAsync(a => a.ResourceId == id &&
            (a.Status == AppointmentStatus.Pending || a.Status == AppointmentStatus.Confirmed) && a.EndsAt >= now, ct))
            return Conflict("Cancel or complete this resource's upcoming appointments before deleting it.");
        item.DeletedAt = now; item.UpdatedAt = now; await db.SaveChangesAsync(ct); return Results.NoContent();
    }

    private static async Task<IResult> SetResourceActive(Guid id, ManagementActiveInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!input.Active) return await DeleteResource(id, db, scope, ct);
        var item = await db.Resources.IgnoreQueryFilters().Where(r => r.Id == id && r.Branch.DeletedAt == null && r.Branch.Business.DeletedAt == null &&
            scope.Branches(true).Any(b => b.Id == r.BranchId)).SingleOrDefaultAsync(ct);
        if (item is null) return Missing();
        if (item.Kind == "staff" && (item.UserId is null || !await db.BranchMemberships.AnyAsync(m => m.BranchId == item.BranchId && m.UserId == item.UserId &&
            (m.Role.Contains(AppRoles.Owner) || m.Role.Contains(AppRoles.Manager) || m.Role.Contains(AppRoles.Staff)) &&
            (!m.User.LockoutEnabled || m.User.LockoutEnd == null || m.User.LockoutEnd <= DateTimeOffset.UtcNow), ct)))
            return Conflict("Restore the staff account's branch membership first.");
        if (item.UserId is Guid user && await db.Resources.AnyAsync(r => r.Id != id && r.BranchId == item.BranchId && r.UserId == user, ct))
            return Conflict("The member already has an active resource in this branch.");
        item.DeletedAt = null; item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct); return Results.Ok(ResourceDto(item));
    }

    private static IQueryable<BranchMembership> ScopedMemberships(AppDbContext db, ApiScope scope) =>
        db.BranchMemberships.Where(m => scope.Branches(true).Any(b => b.Id == m.BranchId));
    private static IQueryable<ManagementMembershipDto> MembershipDtos(IQueryable<BranchMembership> query) => query.Select(x =>
        new ManagementMembershipDto(x.Id, x.BranchId, x.UserId, x.Role, x.User.DisplayName, x.User.Email));

    private static Task<IResult> ListMemberships(AppDbContext db, ApiScope scope, CancellationToken ct, Guid? branchId = null, Guid? userId = null, int page = 1, int pageSize = 25)
    {
        var query = ScopedMemberships(db, scope);
        if (branchId is Guid branch) query = query.Where(x => x.BranchId == branch);
        if (userId is Guid user) query = query.Where(x => x.UserId == user);
        return Page(MembershipDtos(query.OrderBy(x => x.User.DisplayName).ThenBy(x => x.Id)), page, pageSize, ct);
    }

    private static async Task<IResult> CreateMembership(ManagementMembershipInput input, AppDbContext db, ApiScope scope, UserManager<AppUser> users, CancellationToken ct)
    {
        return await Atomic(db, async () =>
        {
            if (!AppRoles.IsValidRoleString(input.Role)) return Invalid("Membership role must be Owner, Manager or Staff.");
            var normalizedRole = AppRoles.NormalizeRoles(input.Role);
            if (!await scope.CanManageBranch(input.BranchId) || !await scope.CanAssignRole(normalizedRole, input.BranchId)) return Denied();
            var user = await users.FindByIdAsync(input.UserId.ToString());
            if (user is null || (user.LockoutEnabled && user.LockoutEnd > DateTimeOffset.UtcNow)) return Invalid("The active account does not exist.");
            var item = await db.BranchMemberships.IgnoreQueryFilters().SingleOrDefaultAsync(m => m.BranchId == input.BranchId && m.UserId == input.UserId, ct);
            if (item is { DeletedAt: null }) return Conflict("The account is already a member of this branch.");
            if (item is null) { item = new BranchMembership { BranchId = input.BranchId, UserId = input.UserId }; db.BranchMemberships.Add(item); }
            item.Role = normalizedRole; item.DeletedAt = null; item.UpdatedAt = DateTimeOffset.UtcNow;
            await db.SaveChangesAsync(ct); await TeamRoleSync.SyncAsync(users, db, user);
            return Results.Created($"/api/v1/admin/memberships/{item.Id}", new ManagementMembershipDto(item.Id, item.BranchId, item.UserId, item.Role, user.DisplayName, user.Email));
        }, ct);
    }

    private static async Task<IResult> UpdateMembership(Guid id, ManagementMembershipInput input, AppDbContext db, ApiScope scope, UserManager<AppUser> users, CancellationToken ct)
    {
        return await Atomic(db, async () =>
        {
            if (!AppRoles.IsValidRoleString(input.Role)) return Invalid("Membership role must be Owner, Manager or Staff.");
            var normalizedRole = AppRoles.NormalizeRoles(input.Role);
            var item = await ScopedMemberships(db, scope).SingleOrDefaultAsync(m => m.Id == id, ct);
            if (item is null) return Missing();
            if (item.BranchId != input.BranchId || item.UserId != input.UserId) return Invalid("Membership branch and account cannot be changed.");
            if (!await scope.CanAssignRole(normalizedRole, item.BranchId) ||
                (item.Role.Contains(AppRoles.Owner) && !await scope.CanAssignRole(AppRoles.Owner, item.BranchId))) return Denied();
            if (item.Role.Contains(AppRoles.Owner) && !normalizedRole.Contains(AppRoles.Owner) &&
                !await OtherOwners(db, item.BranchId, id).AnyAsync(ct))
                return Conflict("A branch's last owner cannot be demoted.");
            item.Role = normalizedRole; item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct);
            var user = await users.FindByIdAsync(item.UserId.ToString());
            if (user is not null) await TeamRoleSync.SyncAsync(users, db, user);
            return Results.Ok(new ManagementMembershipDto(item.Id, item.BranchId, item.UserId, item.Role, user?.DisplayName ?? "", user?.Email));
        }, ct);
    }

    private static async Task<IResult> DeleteMembership(Guid id, AppDbContext db, ApiScope scope, UserManager<AppUser> users, CancellationToken ct)
    {
        return await Atomic(db, async () =>
        {
            var item = await ScopedMemberships(db, scope).SingleOrDefaultAsync(m => m.Id == id, ct);
            if (item is null) return Missing();
            if (item.Role.Contains(AppRoles.Owner) && !await scope.CanAssignRole(AppRoles.Owner, item.BranchId)) return Denied();
            if (item.Role.Contains(AppRoles.Owner) && !await OtherOwners(db, item.BranchId, id).AnyAsync(ct))
                return Conflict("A branch's last owner cannot be removed.");
            var resources = await db.Resources.IgnoreQueryFilters().Where(r => r.DeletedAt == null && r.BranchId == item.BranchId && r.UserId == item.UserId).ToListAsync(ct);
            var resourceIds = resources.Select(r => r.Id).ToArray(); var now = DateTimeOffset.UtcNow;
            if (await db.Appointments.AnyAsync(a => a.ResourceId != null && resourceIds.Contains(a.ResourceId.Value) &&
                (a.Status == AppointmentStatus.Pending || a.Status == AppointmentStatus.Confirmed) && a.EndsAt >= now, ct))
                return Conflict("Cancel or complete the member's upcoming appointments before removing them.");
            foreach (var resource in resources) { resource.DeletedAt = now; resource.UpdatedAt = now; }
            item.DeletedAt = now; item.UpdatedAt = now; await db.SaveChangesAsync(ct);
            if (await users.FindByIdAsync(item.UserId.ToString()) is { } user) await TeamRoleSync.SyncAsync(users, db, user);
            return Results.NoContent();
        }, ct);
    }

    private static async Task<IResult> ListTeam(AppDbContext db, ApiScope scope, CancellationToken ct, string? q = null, Guid? branchId = null, int page = 1, int pageSize = 25)
    {
        var memberships = ScopedMemberships(db, scope).Include(m => m.Branch).ThenInclude(b => b.Business).AsQueryable();
        if (branchId is Guid branch) memberships = memberships.Where(m => m.BranchId == branch);
        var memberUsers = await memberships
            .Select(m => new { m.UserId, m.Role, BranchName = m.Branch.Name, BusinessName = m.Branch.Business.Name, BranchId = m.BranchId, BusinessId = m.Branch.BusinessId, MembershipId = m.Id })
            .ToListAsync(ct);
        var userIds = memberUsers.Select(m => m.UserId).Distinct().ToList();
        var query = db.Users.Where(u => userIds.Contains(u.Id));
        if (!string.IsNullOrWhiteSpace(q)) query = query.Where(u => u.DisplayName.Contains(q) || (u.Email != null && u.Email.Contains(q)) || (u.PhoneNumber != null && u.PhoneNumber.Contains(q)));
        var now = DateTimeOffset.UtcNow;
        var total = await query.CountAsync(ct);
        pageSize = Math.Clamp(pageSize, 1, 1000);
        var users = await query.OrderBy(u => u.DisplayName).ThenBy(u => u.Id).Skip((page - 1) * pageSize).Take(pageSize).ToListAsync(ct);
        var dtos = users.Select(u =>
        {
            var m = memberUsers.FirstOrDefault(x => x.UserId == u.Id);
            return new ManagementPersonDto(
                u.Id,
                u.DisplayName,
                u.Email,
                u.PhoneNumber,
                !u.LockoutEnabled || u.LockoutEnd == null || u.LockoutEnd <= now,
                Role: m?.Role ?? AppRoles.Staff,
                BranchName: m?.BranchName,
                BusinessName: m?.BusinessName,
                BranchId: m?.BranchId,
                BusinessId: m?.BusinessId,
                MembershipId: m?.MembershipId
            );
        }).ToList();
        return Results.Ok(new ApiPage<ManagementPersonDto>(dtos, page, pageSize, total));
    }

    private static async Task<IResult> UpdateTeamMemberRole(Guid userId, ManagementTeamRoleInput input, AppDbContext db, ApiScope scope, UserManager<AppUser> users, CancellationToken ct)
    {
        return await Atomic(db, async () =>
        {
            if (!AppRoles.IsValidRoleString(input.Role)) return Invalid("Role must contain Owner, Manager or Staff.");
            var normalizedRole = AppRoles.NormalizeRoles(input.Role);
            var item = await ScopedMemberships(db, scope).Include(m => m.Branch).ThenInclude(b => b.Business).SingleOrDefaultAsync(m => m.UserId == userId && m.BranchId == input.BranchId, ct);
            if (item is null) return Missing();
            if (!await scope.CanAssignRole(normalizedRole, item.BranchId) ||
                (item.Role.Contains(AppRoles.Owner) && !await scope.CanAssignRole(AppRoles.Owner, item.BranchId))) return Denied();
            if (item.Role.Contains(AppRoles.Owner) && !normalizedRole.Contains(AppRoles.Owner) &&
                !await OtherOwners(db, item.BranchId, item.Id).AnyAsync(ct))
                return Conflict("A branch's last owner cannot be demoted.");
            item.Role = normalizedRole; item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct);
            var user = await users.FindByIdAsync(item.UserId.ToString());
            if (user is not null) await TeamRoleSync.SyncAsync(users, db, user);
            var now = DateTimeOffset.UtcNow;
            return Results.Ok(new ManagementPersonDto(
                user?.Id ?? userId,
                user?.DisplayName ?? "",
                user?.Email,
                user?.PhoneNumber,
                user == null || !user.LockoutEnabled || user.LockoutEnd == null || user.LockoutEnd <= now,
                Role: item.Role,
                BranchName: item.Branch.Name,
                BusinessName: item.Branch.Business?.Name,
                BranchId: item.BranchId,
                BusinessId: item.Branch.BusinessId,
                MembershipId: item.Id
            ));
        }, ct);
    }

    private static async Task<IResult> CreateTeamMember(ManagementTeamMemberInput input, AppDbContext db, ApiScope scope, UserManager<AppUser> users, CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(input.Name) || input.Name.Trim().Length > 200)
            return Invalid("Provide a valid name.");
        if (!UserInputValidation.TryNormalizeIranianMobile(input.Phone, out var phone))
            return Invalid("Mobile number must be 11 digits starting with 09.");
        if (!AppRoles.IsValidRoleString(input.Role))
            return Invalid("Role must contain Owner, Manager or Staff.");
        var normalizedRole = AppRoles.NormalizeRoles(input.Role);
        if (!await scope.CanManageBranch(input.BranchId) || !await scope.CanAssignRole(normalizedRole, input.BranchId))
            return Denied();

        string? email = null;
        if (!string.IsNullOrWhiteSpace(input.Email))
        {
            if (!new System.ComponentModel.DataAnnotations.EmailAddressAttribute().IsValid(input.Email.Trim()))
                return Invalid("Provide a valid email address.");
            email = Clean(input.Email);
        }

        AppUser? user = null;
        if (email is not null)
            user = await users.FindByEmailAsync(email);
        user ??= await users.Users.FirstOrDefaultAsync(u => u.PhoneNumber == phone || u.UserName == phone, ct);

        var password = TemporaryPassword();
        if (user is null)
        {
            user = new AppUser
            {
                UserName = email ?? phone,
                Email = email,
                EmailConfirmed = email is not null,
                DisplayName = Clean(input.Name),
                PhoneNumber = phone,
            };
            var createRes = await users.CreateAsync(user, password);
            if (!createRes.Succeeded) return IdentityError(createRes);
        }

        var existingMembership = await db.BranchMemberships.IgnoreQueryFilters().SingleOrDefaultAsync(m => m.BranchId == input.BranchId && m.UserId == user.Id, ct);
        if (existingMembership is { DeletedAt: null }) return Conflict("The user is already a member of this branch.");
        if (existingMembership is null)
        {
            existingMembership = new BranchMembership { BranchId = input.BranchId, UserId = user.Id, Role = normalizedRole };
            db.BranchMemberships.Add(existingMembership);
        }
        else
        {
            existingMembership.Role = normalizedRole;
            existingMembership.DeletedAt = null;
            existingMembership.UpdatedAt = DateTimeOffset.UtcNow;
        }
        await db.SaveChangesAsync(ct);
        await TeamRoleSync.SyncAsync(users, db, user);

        var branch = await db.Branches.Include(b => b.Business).Where(b => b.Id == input.BranchId).FirstOrDefaultAsync(ct);
        return Results.Created($"/api/v1/admin/team/{user.Id}", new ManagementPersonDto(user.Id, user.DisplayName, user.Email, user.PhoneNumber, true, Role: normalizedRole, BranchName: branch?.Name, BusinessName: branch?.Business?.Name, BranchId: branch?.Id, BusinessId: branch?.BusinessId, MembershipId: existingMembership?.Id));
    }

    private static async Task<IResult> ListCustomers(AppDbContext db, ApiScope scope, CancellationToken ct, string? q = null, Guid? branchId = null, int page = 1, int pageSize = 25)
    {
        var appointments = scope.Appointments();
        if (branchId is Guid branch) appointments = appointments.Where(a => a.BranchId == branch);
        var customerIds = appointments.Select(a => a.CustomerId).Distinct();
        var query = db.Users.Where(u => customerIds.Contains(u.Id));
        if (!string.IsNullOrWhiteSpace(q)) query = query.Where(u => u.DisplayName.Contains(q) || (u.Email != null && u.Email.Contains(q)) || (u.PhoneNumber != null && u.PhoneNumber.Contains(q)));
        var now = DateTimeOffset.UtcNow;
        var total = await query.CountAsync(ct);
        pageSize = Math.Clamp(pageSize, 1, 1000);
        var users = await query.OrderBy(u => u.DisplayName).ThenBy(u => u.Id).Skip((page - 1) * pageSize).Take(pageSize).ToListAsync(ct);
        var pageUserIds = users.Select(u => u.Id).ToList();

        var visits = await appointments
            .Where(a => pageUserIds.Contains(a.CustomerId))
            .GroupBy(a => a.CustomerId)
            .Select(g => new { CustomerId = g.Key, Count = g.Count() })
            .ToDictionaryAsync(g => g.CustomerId, g => g.Count, ct);

        var reviews = await scope.CustomerReviews()
            .Where(r => pageUserIds.Contains(r.CustomerId))
            .GroupBy(r => r.CustomerId)
            .Select(g => new { CustomerId = g.Key, Avg = g.Average(r => (double)r.Rating) })
            .ToDictionaryAsync(g => g.CustomerId, g => g.Avg, ct);

        var dtos = users.Select(u => new ManagementPersonDto(
            u.Id,
            u.DisplayName,
            u.Email,
            u.PhoneNumber,
            !u.LockoutEnabled || u.LockoutEnd == null || u.LockoutEnd <= now,
            Visits: visits.GetValueOrDefault(u.Id, 0),
            Rating: reviews.TryGetValue(u.Id, out var avg) ? avg : null
        )).ToList();

        return Results.Ok(new ApiPage<ManagementPersonDto>(dtos, page, pageSize, total));
    }

    private static async Task<IResult> CreateCustomer(ManagementCustomerInput input, AppDbContext db, ApiScope scope, UserManager<AppUser> users, CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(input.Name) || input.Name.Trim().Length > 200)
            return Invalid("Provide a valid name.");
        if (!UserInputValidation.TryNormalizeIranianMobile(input.Phone, out var phone))
            return Invalid("Mobile number must be 11 digits starting with 09.");
        if (!scope.IsPlatform && !await scope.Branches(true).AnyAsync(ct))
            return Denied();

        string? email = null;
        if (!string.IsNullOrWhiteSpace(input.Email))
        {
            if (!new System.ComponentModel.DataAnnotations.EmailAddressAttribute().IsValid(input.Email.Trim()))
                return Invalid("Provide a valid email address.");
            email = Clean(input.Email);
            if (await users.FindByEmailAsync(email) is not null) return Conflict("A user with this email already exists.");
        }

        if (await users.Users.AnyAsync(u => u.PhoneNumber == phone || u.UserName == phone, ct))
            return Conflict("A user with this mobile number already exists.");

        var password = TemporaryPassword();
        var user = new AppUser
        {
            UserName = email ?? phone,
            Email = email,
            EmailConfirmed = email is not null,
            DisplayName = Clean(input.Name),
            PhoneNumber = phone,
        };
        var createRes = await users.CreateAsync(user, password);
        if (!createRes.Succeeded) return IdentityError(createRes);
        var roleRes = await users.AddToRoleAsync(user, AppRoles.Customer);
        if (!roleRes.Succeeded) return IdentityError(roleRes);

        return Results.Created($"/api/v1/admin/customers/{user.Id}", new ManagementPersonDto(user.Id, user.DisplayName, user.Email, user.PhoneNumber, true));
    }

    private static async Task<IResult> SetPersonActive(Guid id, ManagementActiveInput input, AppDbContext db, ApiScope scope, UserManager<AppUser> users, CancellationToken ct)
    {
        var user = await users.FindByIdAsync(id.ToString());
        if (user is null) return Missing();
        if (user.Id == scope.UserId) return Invalid("Cannot modify your own active status.");
        if (!scope.IsPlatform && !await scope.Branches(true).AnyAsync(ct)) return Denied();
        if (await users.IsInRoleAsync(user, AppRoles.PlatformAdmin)) return Denied();

        user.LockoutEnabled = true;
        user.LockoutEnd = input.Active ? null : DateTimeOffset.MaxValue;
        var updateRes = await users.UpdateAsync(user);
        if (!updateRes.Succeeded) return IdentityError(updateRes);
        await users.UpdateSecurityStampAsync(user);
        return Results.Ok(new ManagementPersonDto(user.Id, user.DisplayName, user.Email, user.PhoneNumber, input.Active));
    }

    private static IQueryable<Service> ScopedServices(AppDbContext db, ApiScope scope, bool managed = false, bool includeInactive = false) =>
        (includeInactive ? db.Services.IgnoreQueryFilters() : db.Services).Where(s => s.Business.DeletedAt == null && scope.Businesses(managed).Any(b => b.Id == s.BusinessId));
    private static IQueryable<ManagementServiceDto> ServiceDtos(IQueryable<Service> query, ApiScope scope) => query.Select(s =>
        new ManagementServiceDto(s.Id, s.BusinessId, s.CatalogItemId, s.Name, s.Description, s.DurationMinutes, s.Price, s.Currency,
            s.BranchServices.Where(bs => bs.DeletedAt == null && scope.Branches().Any(b => b.Id == bs.BranchId)).Select(bs => bs.BranchId).ToArray(),
            s.ServiceResources.Where(sr => sr.DeletedAt == null && scope.Branches().Any(b => b.Id == sr.Resource.BranchId) && sr.Resource.DeletedAt == null).Select(sr => sr.ResourceId).ToArray(), s.DeletedAt == null, s.CancellationNoticeMinutes, s.SortOrder));

    private static Task<IResult> ListServices(AppDbContext db, ApiScope scope, CancellationToken ct, Guid? businessId = null, Guid? branchId = null, string? q = null, bool includeInactive = false, int page = 1, int pageSize = 25)
    {
        var query = ScopedServices(db, scope, includeInactive: includeInactive);
        if (businessId is Guid business) query = query.Where(s => s.BusinessId == business);
        if (branchId is Guid branch) query = query.Where(s => s.BranchServices.Any(bs => bs.BranchId == branch && scope.Branches().Any(b => b.Id == branch)));
        if (!string.IsNullOrWhiteSpace(q)) query = query.Where(s => s.Name.Contains(q) || s.Description.Contains(q));
        return Page(ServiceDtos(query.OrderBy(s => s.SortOrder).ThenBy(s => s.Name).ThenBy(s => s.Id), scope), page, pageSize, ct);
    }

    private static async Task<IResult> GetService(Guid id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await ServiceDtos(ScopedServices(db, scope).Where(s => s.Id == id), scope).SingleOrDefaultAsync(ct);
        return item is null ? Missing() : Results.Ok(item);
    }

    private static async Task<IResult?> ValidateService(ManagementServiceInput input, Guid? id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!CancellationPolicy.IsValid(input.CancellationNoticeMinutes) || !Text(input.Name, 200, true) || !Text(input.Description, 5000) || input.DurationMinutes is < 5 or > 1440 ||
            input.Price is < 0 or > 9999999999999999.99m || decimal.Round(input.Price, 2) != input.Price || !Regex.IsMatch(input.Currency ?? "", "^[A-Z]{3}$") || input.SortOrder is < 0 or > 100000)
            return Invalid("Provide a name, duration from 5 to 1440, nonnegative price, sort order from 0 to 100000 and a three-letter currency.");
        if (!await scope.CanManageBusiness(input.BusinessId)) return Missing();
        if (input.CatalogItemId is Guid catalog)
        {
            if (!await db.ServiceCatalogItems.AnyAsync(c => c.Id == catalog && c.IsPublished, ct) &&
                !await db.Services.IgnoreQueryFilters().AnyAsync(s => s.Id == id && s.CatalogItemId == catalog, ct)) return Invalid("The catalog service is not available.");
            if (await db.Services.IgnoreQueryFilters().AnyAsync(s => s.BusinessId == input.BusinessId && s.CatalogItemId == catalog && s.Id != id, ct))
                return Conflict("This catalog service already belongs to the business.");
        }
        if (input.ResourceIds is { Length: > 100 }) return Invalid("At most 100 resources can be assigned.");
        if (input.BranchId is Guid branch)
        {
            if (!await scope.CanManageBranch(branch) || !await db.Branches.AnyAsync(b => b.Id == branch && b.BusinessId == input.BusinessId, ct)) return Missing();
            var ids = (input.ResourceIds ?? []).Distinct().ToArray();
            if (await db.Resources.CountAsync(r => ids.Contains(r.Id) && r.BranchId == branch && r.Kind == "staff", ct) != ids.Length)
                return Invalid("Every assigned resource must be active staff in the selected branch.");
        }
        else if (input.ResourceIds is { Length: > 0 }) return Invalid("Select a branch when assigning resources.");
        return null;
    }

    private static void ApplyService(Service item, ManagementServiceInput input)
    {
        item.Name = Clean(input.Name); item.Description = Clean(input.Description); item.CatalogItemId = input.CatalogItemId;
        item.CancellationNoticeMinutes = input.CancellationNoticeMinutes; item.DurationMinutes = input.DurationMinutes; item.Price = input.Price; item.Currency = input.Currency; item.SortOrder = input.SortOrder; item.UpdatedAt = DateTimeOffset.UtcNow;
    }

    private static async Task SetServiceAssignments(Service item, ManagementServiceInput input, AppDbContext db, CancellationToken ct)
    {
        if (input.BranchId is not Guid branch) return;
        var assignment = await db.BranchServices.IgnoreQueryFilters().SingleOrDefaultAsync(bs => bs.BranchId == branch && bs.ServiceId == item.Id, ct);
        if (assignment is null) { assignment = new BranchService { BranchId = branch, Service = item }; db.BranchServices.Add(assignment); }
        assignment.DeletedAt = null; assignment.Price = null; assignment.UpdatedAt = DateTimeOffset.UtcNow;
        if (input.ResourceIds is null) return;
        var resources = await db.Resources.Where(r => r.BranchId == branch).Select(r => r.Id).ToArrayAsync(ct);
        var existing = await db.ServiceResources.IgnoreQueryFilters().Where(sr => sr.ServiceId == item.Id && resources.Contains(sr.ResourceId)).ToListAsync(ct);
        var selected = input.ResourceIds.Distinct().ToHashSet();
        foreach (var link in existing) { link.DeletedAt = selected.Contains(link.ResourceId) ? null : DateTimeOffset.UtcNow; link.UpdatedAt = DateTimeOffset.UtcNow; }
        var allIds = existing.Select(sr => sr.ResourceId).ToHashSet();
        db.ServiceResources.AddRange(selected.Where(id => !allIds.Contains(id)).Select(id => new ServiceResource { Service = item, ResourceId = id }));
    }

    private static async Task<IResult> CreateService(ManagementServiceInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (await EnsureActivePlanForBusinessAsync(db, scope, input.BusinessId, ct) is { } planErr) return planErr;
        if (await ValidateService(input, null, db, scope, ct) is { } error) return error;
        var item = new Service { BusinessId = input.BusinessId, Name = Clean(input.Name) }; ApplyService(item, input); db.Services.Add(item);
        await SetServiceAssignments(item, input, db, ct); await db.SaveChangesAsync(ct);
        return Results.Created($"/api/v1/admin/services/{item.Id}", await ServiceDtos(ScopedServices(db, scope).Where(s => s.Id == item.Id), scope).SingleAsync(ct));
    }

    private static async Task<IResult> UpdateService(Guid id, ManagementServiceInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!await scope.CanManageService(id, ct)) return Missing();
        var item = await ScopedServices(db, scope, true).SingleOrDefaultAsync(s => s.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBusinessAsync(db, scope, item.BusinessId, ct) is { } planErr) return planErr;
        if (input.BusinessId != item.BusinessId) return Invalid("A service cannot be moved to another business.");
        if (await ValidateService(input, id, db, scope, ct) is { } error) return error;
        if (input.BranchId is Guid branch && item.Price != input.Price)
        {
            foreach (var assignment in await db.BranchServices.Where(bs => bs.ServiceId == id && bs.BranchId != branch && bs.Price == null).ToListAsync(ct))
                assignment.Price = item.Price;
        }
        ApplyService(item, input); await SetServiceAssignments(item, input, db, ct); await db.SaveChangesAsync(ct);
        return await GetService(id, db, scope, ct);
    }

    private static async Task<IResult> DeleteService(Guid id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!await scope.CanManageService(id, ct)) return Missing();
        var item = await ScopedServices(db, scope, true).SingleOrDefaultAsync(s => s.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBusinessAsync(db, scope, item.BusinessId, ct) is { } planErr) return planErr;
        var now = DateTimeOffset.UtcNow;
        if (await db.Appointments.IgnoreQueryFilters().AnyAsync(a => a.DeletedAt == null && (a.ServiceId == id || a.Services.Any(s => s.ServiceId == id)) &&
            (a.Status == AppointmentStatus.Pending || a.Status == AppointmentStatus.Confirmed) && a.EndsAt >= now, ct))
            return Conflict("Cancel or complete upcoming appointments before deleting this service.");
        item.DeletedAt = now; item.UpdatedAt = now; await db.SaveChangesAsync(ct); return Results.NoContent();
    }

    private static async Task<IResult> SetServiceActive(Guid id, ManagementActiveInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!input.Active) return await DeleteService(id, db, scope, ct);
        if (!await scope.CanManageService(id, ct)) return Missing();
        var item = await ScopedServices(db, scope, true, true).SingleOrDefaultAsync(s => s.Id == id, ct);
        if (item is null) return Missing();
        item.DeletedAt = null; item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct); return await GetService(id, db, scope, ct);
    }

    private static async Task<IResult> ListBranchServices(Guid branchId, AppDbContext db, ApiScope scope, CancellationToken ct, int page = 1, int pageSize = 25)
    {
        if (!await scope.Branches().AnyAsync(b => b.Id == branchId, ct)) return Missing();
        return await Page(db.BranchServices.Where(bs => bs.BranchId == branchId && bs.Service.DeletedAt == null && bs.Service.Business.DeletedAt == null)
            .OrderBy(bs => bs.Service.Name).ThenBy(bs => bs.Id).Select(bs => new ManagementBranchServiceDto(bs.Id, bs.BranchId, bs.ServiceId, bs.Price, bs.Price ?? bs.Service.Price, bs.Service.Name, bs.CancellationNoticeMinutes)), page, pageSize, ct);
    }

    private static async Task<IResult> AssignBranchService(Guid branchId, Guid serviceId, ManagementBranchServiceInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!CancellationPolicy.IsValid(input.CancellationNoticeMinutes) || input.Price is < 0 or > 9999999999999999.99m || (input.Price is decimal price && decimal.Round(price, 2) != price)) return Invalid("The branch price must be nonnegative and have at most two decimal places.");
        if (!await scope.CanManageBranch(branchId)) return Missing();
        if (!await db.Services.AnyAsync(s => s.Id == serviceId && db.Branches.Any(b => b.Id == branchId && b.BusinessId == s.BusinessId), ct))
            return Invalid("The active service and branch must belong to the same business.");
        var item = await db.BranchServices.IgnoreQueryFilters().SingleOrDefaultAsync(bs => bs.BranchId == branchId && bs.ServiceId == serviceId, ct);
        if (item is null) { item = new BranchService { BranchId = branchId, ServiceId = serviceId }; db.BranchServices.Add(item); }
        item.CancellationNoticeMinutes = input.CancellationNoticeMinutes; item.DeletedAt = null; item.Price = input.Price; item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct);
        var service = await db.Services.SingleAsync(s => s.Id == serviceId, ct);
        return Results.Ok(new ManagementBranchServiceDto(item.Id, branchId, serviceId, item.Price, item.Price ?? service.Price, service.Name, item.CancellationNoticeMinutes));
    }

    private static async Task<IResult> RemoveBranchService(Guid branchId, Guid serviceId, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!await scope.CanManageBranch(branchId)) return Missing();
        var item = await db.BranchServices.SingleOrDefaultAsync(bs => bs.BranchId == branchId && bs.ServiceId == serviceId, ct);
        if (item is null) return Missing();
        var now = DateTimeOffset.UtcNow;
        if (await db.Appointments.AnyAsync(a => a.BranchId == branchId && (a.ServiceId == serviceId || a.Services.Any(s => s.ServiceId == serviceId)) &&
            (a.Status == AppointmentStatus.Pending || a.Status == AppointmentStatus.Confirmed) && a.EndsAt >= now, ct))
            return Conflict("Cancel or complete upcoming appointments before removing this assignment.");
        item.DeletedAt = now; item.UpdatedAt = now; await db.SaveChangesAsync(ct); return Results.NoContent();
    }

    private static async Task<IResult> ListResourceServices(Guid resourceId, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var resource = await ScopedResources(db, scope).SingleOrDefaultAsync(r => r.Id == resourceId, ct);
        if (resource is null) return Missing();
        var serviceIds = await db.ServiceResources.Where(sr => sr.ResourceId == resourceId && sr.Service.DeletedAt == null &&
            sr.Service.BranchServices.Any(bs => bs.BranchId == resource.BranchId)).OrderBy(sr => sr.ServiceId).Select(sr => sr.ServiceId).ToArrayAsync(ct);
        return Results.Ok(new ManagementResourceServicesInput(serviceIds));
    }

    private static async Task<IResult> AssignResourceServices(Guid resourceId, ManagementResourceServicesInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var resource = await ScopedResources(db, scope, true).Include(r => r.Branch).SingleOrDefaultAsync(r => r.Id == resourceId, ct);
        if (resource is null) return Missing();
        if (resource.Kind != "staff" || input.ServiceIds is null || input.ServiceIds.Length > 100) return Invalid("Select up to 100 services for an active staff resource.");
        var selected = input.ServiceIds.Distinct().ToHashSet();
        if (await db.Services.CountAsync(s => selected.Contains(s.Id) && s.BusinessId == resource.Branch.BusinessId &&
            s.BranchServices.Any(bs => bs.BranchId == resource.BranchId), ct) != selected.Count)
            return Invalid("Every service must be active and assigned to the resource's branch.");
        var existing = await db.ServiceResources.IgnoreQueryFilters().Where(sr => sr.ResourceId == resourceId).ToListAsync(ct);
        foreach (var link in existing) { link.DeletedAt = selected.Contains(link.ServiceId) ? null : DateTimeOffset.UtcNow; link.UpdatedAt = DateTimeOffset.UtcNow; }
        var allIds = existing.Select(sr => sr.ServiceId).ToHashSet();
        db.ServiceResources.AddRange(selected.Where(id => !allIds.Contains(id)).Select(id => new ServiceResource { ResourceId = resourceId, ServiceId = id }));
        await db.SaveChangesAsync(ct); return Results.Ok(new ManagementResourceServicesInput(selected.Order().ToArray()));
    }

    private static IQueryable<AvailabilityRule> ScopedAvailability(AppDbContext db, ApiScope scope) => db.AvailabilityRules.Where(r =>
        scope.Businesses().Any(b => b.Id == r.BusinessId) &&
        (r.BranchId == null || scope.Branches().Any(b => b.Id == r.BranchId)) &&
        (r.ResourceId == null || db.Resources.Any(resource => resource.Id == r.ResourceId && resource.BranchId == r.BranchId)));
    private static IQueryable<ManagementAvailabilityDto> AvailabilityDtos(IQueryable<AvailabilityRule> query) => query.Select(r =>
        new ManagementAvailabilityDto(r.Id, r.BusinessId, r.BranchId, r.ResourceId, r.EffectiveDate, r.DayOfWeek.ToString(), r.StartsAt, r.EndsAt, r.IsAvailable,
            r.Business.Name, r.Branch != null ? r.Branch.Name : null, r.Resource != null ? r.Resource.Name : null));

    private static Task<IResult> ListAvailability(AppDbContext db, ApiScope scope, CancellationToken ct, Guid? businessId = null, Guid? branchId = null,
        Guid? resourceId = null, DateOnly? from = null, DateOnly? to = null, int page = 1, int pageSize = 25)
    {
        var query = ScopedAvailability(db, scope);
        if (businessId is Guid business) query = query.Where(r => r.BusinessId == business);
        // Business-wide intervals also govern the selected branch. The branch
        // must itself be accessible, even when the actor can read its business
        // through a different branch membership. Mutation checks stay separate.
        if (branchId is Guid branch) query = query.Where(r => (r.BranchId == null || r.BranchId == branch) &&
            scope.Branches().Any(b => b.Id == branch && b.BusinessId == r.BusinessId));
        if (resourceId is Guid resource) query = query.Where(r => r.ResourceId == resource);
        if (from is DateOnly start) query = query.Where(r => r.EffectiveDate == null || r.EffectiveDate >= start);
        if (to is DateOnly end) query = query.Where(r => r.EffectiveDate == null || r.EffectiveDate <= end);
        return Page(AvailabilityDtos(query.OrderBy(r => r.EffectiveDate).ThenBy(r => r.StartsAt).ThenBy(r => r.Id)), page, pageSize, ct);
    }

    private static async Task<IResult?> ValidateAvailability(ManagementAvailabilityInput input, Guid? id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (input.EndsAt <= input.StartsAt) return Invalid("The availability end must be after the start.");
        if (!await scope.CanManageBusiness(input.BusinessId)) return Missing();
        if (input.BranchId is Guid branch)
        {
            if (!await scope.CanManageBranch(branch) || !await db.Branches.AnyAsync(b => b.Id == branch && b.BusinessId == input.BusinessId, ct)) return Missing();
        }
        else if (!scope.IsPlatform || input.ResourceId is not null) return Denied();
        if (input.ResourceId is Guid resource && !await db.Resources.AnyAsync(r => r.Id == resource && r.BranchId == input.BranchId && r.Kind == "staff", ct))
            return Invalid("The staff resource must belong to the selected active branch.");
        var zoneId = input.BranchId is Guid branchId ? await db.Branches.Where(b => b.Id == branchId).Select(b => b.TimeZoneId).SingleAsync(ct) : "Asia/Tehran";
        var localNow = TimeZoneInfo.ConvertTime(DateTimeOffset.UtcNow, BranchClock.Zone(zoneId));
        var today = DateOnly.FromDateTime(localNow.DateTime);
        if (input.EffectiveDate < today || (input.EffectiveDate == today && input.StartsAt <= TimeOnly.FromDateTime(localNow.DateTime)))
            return Invalid("Availability must start in the future in the branch's time zone.");
        if (await db.AvailabilityRules.AnyAsync(r => r.Id != id && r.BusinessId == input.BusinessId && r.BranchId == input.BranchId && r.ResourceId == input.ResourceId &&
            r.EffectiveDate == input.EffectiveDate && r.IsAvailable == input.IsAvailable && r.StartsAt < input.EndsAt && input.StartsAt < r.EndsAt, ct))
            return Conflict("An availability interval of the same type already overlaps this date and scope.");
        return null;
    }

    private static async Task<bool> CanEditAvailability(AvailabilityRule rule, ApiScope scope) =>
        rule.BranchId is Guid branch ? await scope.CanManageBranch(branch) : scope.IsPlatform && await scope.CanManageBusiness(rule.BusinessId);

    private static void ApplyAvailability(AvailabilityRule item, ManagementAvailabilityInput input)
    {
        item.BusinessId = input.BusinessId; item.BranchId = input.BranchId; item.ResourceId = input.ResourceId;
        item.EffectiveDate = input.EffectiveDate; item.DayOfWeek = input.EffectiveDate.DayOfWeek; item.StartsAt = input.StartsAt;
        item.EndsAt = input.EndsAt; item.IsAvailable = input.IsAvailable; item.UpdatedAt = DateTimeOffset.UtcNow;
    }

    private static ManagementAvailabilityDto AvailabilityDto(AvailabilityRule r) => new(r.Id, r.BusinessId, r.BranchId, r.ResourceId, r.EffectiveDate, r.DayOfWeek.ToString(), r.StartsAt, r.EndsAt, r.IsAvailable,
        r.Business?.Name, r.Branch?.Name, r.Resource?.Name);

    private static async Task<IResult> CreateAvailability(ManagementAvailabilityInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (await EnsureActivePlanForBusinessAsync(db, scope, input.BusinessId, ct) is { } planErr) return planErr;
        if (await ValidateAvailability(input, null, db, scope, ct) is { } error) return error;
        var item = new AvailabilityRule(); ApplyAvailability(item, input); db.AvailabilityRules.Add(item); await db.SaveChangesAsync(ct);
        return Results.Created($"/api/v1/admin/availability/{item.Id}", AvailabilityDto(item));
    }

    private static async Task<IResult> UpdateAvailability(Guid id, ManagementAvailabilityInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await ScopedAvailability(db, scope).SingleOrDefaultAsync(r => r.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBusinessAsync(db, scope, item.BusinessId, ct) is { } planErr) return planErr;
        if (!await CanEditAvailability(item, scope)) return Denied();
        if (input.BusinessId != item.BusinessId || input.BranchId != item.BranchId || input.ResourceId != item.ResourceId)
            return Invalid("An availability interval cannot be moved to another scope.");
        if (await ValidateAvailability(input, id, db, scope, ct) is { } error) return error;
        ApplyAvailability(item, input); await db.SaveChangesAsync(ct); return Results.Ok(AvailabilityDto(item));
    }

    private static async Task<IResult> DeleteAvailability(Guid id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await ScopedAvailability(db, scope).Include(r => r.Branch).SingleOrDefaultAsync(r => r.Id == id, ct);
        if (item is null) return Missing();
        if (!await CanEditAvailability(item, scope)) return Denied();
        var today = BranchClock.Today(item.Branch?.TimeZoneId);
        if (item.EffectiveDate is DateOnly date && date < today) return Conflict("Past availability intervals cannot be deleted.");
        item.DeletedAt = DateTimeOffset.UtcNow; item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct); return Results.NoContent();
    }

    // Scope predicates remain explicit, while archived service/resource names are retained for appointment history.
    private static IQueryable<ManagementAppointmentDto> AppointmentDtos(IQueryable<Appointment> query) => query.IgnoreQueryFilters().Select(a =>
        new ManagementAppointmentDto(a.Id, a.BranchId, a.Branch.BusinessId, a.ServiceId, a.ResourceId, a.CustomerId, a.StartsAt, a.EndsAt,
            a.Status.ToString(), a.FinalPrice, a.Currency, a.CustomerNote, a.Branch.Name, a.Service.Name, a.Resource == null ? null : a.Resource.Name,
            a.Customer.DisplayName, a.Customer.Email, a.Customer.PhoneNumber, a.Branch.Business.Name, a.Branch.TimeZoneId,
            a.Services.Where(s => s.DeletedAt == null).OrderBy(s => s.Id).Select(s => s.Service.Name).ToArray(), a.TrackingCode,
            a.DepositRequired, a.DepositPercentage, a.DepositAmount, a.DepositTrackingCode, a.DepositPaidAt, a.DepositReceiptData != null, a.CancelledBy));

    private static async Task<IResult> ListAppointments(ApiScope scope, CancellationToken ct, Guid? businessId = null, Guid? branchId = null, Guid? resourceId = null,
        Guid? customerId = null, DateTimeOffset? from = null, DateTimeOffset? to = null, DateOnly? date = null, string? status = null, int page = 1, int pageSize = 25)
    {
        var query = scope.Appointments();
        if (businessId is Guid business) query = query.Where(a => a.Branch.BusinessId == business);
        if (branchId is Guid branch) query = query.Where(a => a.BranchId == branch);
        if (resourceId is Guid resource) query = query.Where(a => a.ResourceId == resource);
        if (customerId is Guid customer) query = query.Where(a => a.CustomerId == customer);
        if (from is DateTimeOffset start) query = query.Where(a => a.EndsAt > start);
        if (to is DateTimeOffset end) query = query.Where(a => a.StartsAt < end);
        if (from is not null && to is not null && from >= to) return Invalid("from must be before to.");
        if (date is DateOnly day)
        {
            if (day.Year is < 1900 or > 9998) return Invalid("The calendar date is out of range.");
            var branches = scope.Branches();
            if (businessId is Guid dateBusiness) branches = branches.Where(b => b.BusinessId == dateBusiness);
            if (branchId is Guid dateBranch) branches = branches.Where(b => b.Id == dateBranch);
            var zones = await branches.Select(b => new { b.Id, b.TimeZoneId }).ToListAsync(ct);
            var parameter = System.Linq.Expressions.Expression.Parameter(typeof(Appointment), "appointment");
            System.Linq.Expressions.Expression predicate = System.Linq.Expressions.Expression.Constant(false);
            foreach (var zone in zones)
            {
                var (windowStart, windowEnd) = BookingPolicy.UtcDayWindow(day, BranchClock.Zone(zone.TimeZoneId));
                var inBranch = System.Linq.Expressions.Expression.Equal(System.Linq.Expressions.Expression.Property(parameter, nameof(Appointment.BranchId)), System.Linq.Expressions.Expression.Constant(zone.Id));
                var overlapsStart = System.Linq.Expressions.Expression.GreaterThan(System.Linq.Expressions.Expression.Property(parameter, nameof(Appointment.EndsAt)), System.Linq.Expressions.Expression.Constant(windowStart));
                var overlapsEnd = System.Linq.Expressions.Expression.LessThan(System.Linq.Expressions.Expression.Property(parameter, nameof(Appointment.StartsAt)), System.Linq.Expressions.Expression.Constant(windowEnd));
                predicate = System.Linq.Expressions.Expression.OrElse(predicate, System.Linq.Expressions.Expression.AndAlso(inBranch,
                    System.Linq.Expressions.Expression.AndAlso(overlapsStart, overlapsEnd)));
            }
            query = query.Where(System.Linq.Expressions.Expression.Lambda<Func<Appointment, bool>>(predicate, parameter));
        }
        if (status is not null)
        {
            if (!StrictEnum<AppointmentStatus>(status, out var parsed)) return Invalid("The appointment status is invalid.");
            query = query.Where(a => a.Status == parsed);
        }
        return await Page(AppointmentDtos(query.OrderBy(a => a.StartsAt).ThenBy(a => a.Id)), page, pageSize, ct);
    }

    private static async Task<IResult> GetAppointment(Guid id, ApiScope scope, CancellationToken ct)
    {
        var item = await AppointmentDtos(scope.Appointments().Where(a => a.Id == id)).SingleOrDefaultAsync(ct);
        return item is null ? Missing() : Results.Ok(item);
    }

    private static async Task<IResult> GetRescheduleOptions(Guid id, DateOnly? date, AppointmentBookingService booking, ApiScope scope, CancellationToken ct)
    {
        var appt = await scope.Appointments().Include(a => a.Branch).SingleOrDefaultAsync(a => a.Id == id, ct);
        if (appt is null) return Missing();
        var day = date ?? BranchClock.LocalDate(appt.StartsAt, appt.Branch.TimeZoneId);
        var options = await booking.GetRescheduleOptionsAsync(id, day, ct);
        return Results.Ok(options);
    }

    private static async Task<IResult> ChangeAppointmentStatus(Guid id, ManagementStatusInput input, AppDbContext db, ApiScope scope, AppointmentBookingService booking, CancellationToken ct)
    {
        if (!StrictEnum<AppointmentStatus>(input.Status, out var status)) return Invalid("The appointment status is invalid.");
        var item = await scope.Appointments().SingleOrDefaultAsync(a => a.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBranchAsync(db, scope, item.BranchId, ct) is { } planErr) return planErr;
        var now = DateTimeOffset.UtcNow;
        if (!BookingPolicy.CanTransition(item.Status, status, item.StartsAt, now)) return Conflict("This appointment status transition is not allowed.");

        if (status == AppointmentStatus.Confirmed && item.Status == AppointmentStatus.Pending)
        {
            var failure = await booking.ConfirmAsync(id, input.NewStartsAt, ct);
            if (failure is not null)
            {
                return failure switch
                {
                    ConfirmFailure.NotFound => Missing(),
                    ConfirmFailure.NotPending => Conflict("This appointment is not pending."),
                    ConfirmFailure.CustomerOverlap => Conflict("Customer has an overlapping appointment."),
                    ConfirmFailure.InvalidTime => Invalid("The selected time is invalid."),
                    _ => Conflict("The selected slot is unavailable.")
                };
            }
        }
        else
        {
            item.Status = status;
            if (status == AppointmentStatus.Cancelled)
            {
                var actorName = await db.Users.AsNoTracking()
                    .Where(u => u.Id == scope.UserId)
                    .Select(u => u.DisplayName)
                    .FirstOrDefaultAsync(ct);
                item.CancelledBy = string.IsNullOrWhiteSpace(actorName) ? "مدیریت" : actorName;
            }
            item.UpdatedAt = now;
            await db.SaveChangesAsync(ct);
        }
        return await GetAppointment(id, scope, ct);
    }

    private static async Task<IResult> MoveAppointment(Guid id, MoveAppointmentInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await scope.Appointments().SingleOrDefaultAsync(a => a.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBranchAsync(db, scope, item.BranchId, ct) is { } planErr) return planErr;

        var result = await AppointmentMoveService.MoveOrSwapAsync(
            db,
            id,
            input.TargetStartsAt,
            input.SwapWithAppointmentId,
            input.AllowOverlap,
            ct);

        if (!result.Success)
        {
            return result.StatusCode switch
            {
                404 => Missing(),
                400 => Invalid(result.Error ?? "درخواست نامعتبر است."),
                _ => Conflict(result.Error ?? "امکان جابجایی نوبت وجود ندارد.")
            };
        }

        return await GetAppointment(id, scope, ct);
    }

    private static async Task<IResult> CreateWalkInAppointment(WalkInAppointmentInput input, AppDbContext db, ApiScope scope, UserManager<AppUser> userManager, CancellationToken ct)
    {
        var requestedServiceIds = (input.ServiceIds is { Count: > 0 }
                ? input.ServiceIds
                : input.ServiceId is { } sid && sid != Guid.Empty ? [sid] : Array.Empty<Guid>())
            .Where(id => id != Guid.Empty)
            .Distinct()
            .ToList();

        if (input.BranchId == Guid.Empty || requestedServiceIds.Count == 0)
            return Invalid("شعبه و حداقل یک نوع خدمت الزامی هستند.");

        var branch = await scope.Branches(true).SingleOrDefaultAsync(b => b.Id == input.BranchId, ct);
        if (branch is null) return Missing();
        if (await EnsureActivePlanForBranchAsync(db, scope, branch.Id, ct) is { } planErr) return planErr;

        var services = await db.Services
            .Where(s => requestedServiceIds.Contains(s.Id) && s.DeletedAt == null)
            .ToListAsync(ct);
        if (services.Count != requestedServiceIds.Count) return Missing();

        var servicesById = services.ToDictionary(s => s.Id);
        var orderedServices = requestedServiceIds.Select(id => servicesById[id]).ToList();

        AppUser? customer = null;
        string? normalizedPhone = null;
        if (!string.IsNullOrWhiteSpace(input.PhoneNumber) && UserInputValidation.TryNormalizeIranianMobile(input.PhoneNumber, out var phone))
        {
            normalizedPhone = phone;
            customer = await userManager.Users.FirstOrDefaultAsync(u => u.PhoneNumber == phone || u.UserName == phone, ct);
        }

        if (customer is not null)
        {
            var incomingName = input.CustomerName?.Trim();
            if (!string.IsNullOrWhiteSpace(incomingName) &&
                (string.IsNullOrWhiteSpace(customer.DisplayName) || customer.DisplayName == "مشتری متفرقه"))
            {
                customer.DisplayName = incomingName;
                await userManager.UpdateAsync(customer);
            }
        }
        else
        {
            var randomSuffix = Guid.NewGuid().ToString("N")[..8];
            var userName = normalizedPhone ?? $"walkin_{randomSuffix}";

            customer = new AppUser
            {
                Id = Guid.CreateVersion7(),
                UserName = userName,
                DisplayName = string.IsNullOrWhiteSpace(input.CustomerName) ? "مشتری متفرقه" : input.CustomerName.Trim(),
                PhoneNumber = normalizedPhone,
                LockoutEnabled = true,
                SecurityStamp = Guid.NewGuid().ToString()
            };

            // ایجاد کاربر حضوری بدون رمز عبور تا در صورت مراجعه بعدی بتواند با همین شماره ثبت‌نام و تاریخچه خود را حفظ کند
            var createRes = await userManager.CreateAsync(customer);
            if (!createRes.Succeeded)
                return Invalid(string.Join(", ", createRes.Errors.Select(e => e.Description)));
            await userManager.AddToRoleAsync(customer, AppRoles.Customer);
        }

        var totalDurationMinutes = Math.Max(1, orderedServices.Sum(s => s.DurationMinutes));
        var totalPrice = orderedServices.Sum(s => s.Price);
        var start = input.StartsAt.ToUniversalTime();
        var end = start.AddMinutes(totalDurationMinutes);

        if (input.ResourceId is Guid resId)
        {
            var hasOverlap = await db.Appointments.AnyAsync(a =>
                a.DeletedAt == null &&
                a.Status != AppointmentStatus.Cancelled &&
                a.ResourceId == resId &&
                a.StartsAt < end && a.EndsAt > start, ct);
            if (hasOverlap)
                return Conflict("این ارائه‌دهنده در بازه زمانی انتخاب‌شده نوبت فعال دیگری دارد.");
        }

        var appointment = new Appointment
        {
            BranchId = branch.Id,
            ServiceId = orderedServices[0].Id,
            ResourceId = input.ResourceId,
            CustomerId = customer.Id,
            StartsAt = start,
            EndsAt = end,
            FinalPrice = totalPrice,
            Currency = "IRR",
            Status = AppointmentStatus.Confirmed,
            CustomerNote = string.IsNullOrWhiteSpace(input.Note) ? "مراجعه حضوری / متفرقه" : input.Note.Trim(),
            CreatedAt = DateTimeOffset.UtcNow,
            UpdatedAt = DateTimeOffset.UtcNow
        };

        foreach (var service in orderedServices)
        {
            appointment.Services.Add(new AppointmentService
            {
                ServiceId = service.Id,
                Price = service.Price,
                DurationMinutes = service.DurationMinutes
            });
        }

        db.Appointments.Add(appointment);
        try
        {
            await db.SaveChangesAsync(ct);
        }
        catch (DbUpdateException ex) when (ex.InnerException is Npgsql.PostgresException { SqlState: Npgsql.PostgresErrorCodes.ExclusionViolation })
        {
            return Conflict("این ارائه‌دهنده در بازه زمانی انتخاب‌شده نوبت فعال دیگری دارد.");
        }

        return await GetAppointment(appointment.Id, scope, ct);
    }

    private static IQueryable<ManagementReviewDto> ReviewDtos(IQueryable<Review> query) => query.Select(r =>
        new ManagementReviewDto(r.Id, r.BusinessId, r.BranchId, r.CustomerId, r.AppointmentId, r.Rating, r.Comment, r.ManagerReply,
            r.Status.ToString(), r.Customer.DisplayName, r.DeletedAt == null, r.CreatedAt,
            r.Business.Name, r.Branch != null ? r.Branch.Name : null));

    private static Task<IResult> ListReviews(ApiScope scope, CancellationToken ct, Guid? businessId = null, Guid? branchId = null, Guid? customerId = null,
        string? status = null, int? rating = null, bool includeInactive = false, int page = 1, int pageSize = 25)
    {
        var query = scope.Reviews();
        if (!includeInactive) query = query.Where(r => r.DeletedAt == null);
        if (businessId is Guid business) query = query.Where(r => r.BusinessId == business);
        if (branchId is Guid branch) query = query.Where(r => r.BranchId == branch);
        if (customerId is Guid customer) query = query.Where(r => r.CustomerId == customer);
        if (rating is int score)
        {
            if (score is < 1 or > 5) return Task.FromResult(Invalid("Rating must be between 1 and 5."));
            query = query.Where(r => r.Rating == score);
        }
        if (status is not null)
        {
            if (!StrictEnum<ReviewStatus>(status, out var parsed)) return Task.FromResult(Invalid("The review status is invalid."));
            query = query.Where(r => r.Status == parsed);
        }
        return Page(ReviewDtos(query.OrderByDescending(r => r.CreatedAt).ThenBy(r => r.Id)), page, pageSize, ct);
    }

    private static async Task<IResult> ModerateReview(Guid id, ManagementModerationInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!StrictEnum<ReviewStatus>(input.Status, out var status) || !Text(input.ManagerReply, 2000)) return Invalid("Provide a valid review status and a reply of at most 2000 characters.");
        var item = await scope.Reviews().SingleOrDefaultAsync(r => r.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBusinessAsync(db, scope, item.BusinessId, ct) is { } planErr) return planErr;
        item.Status = status;
        if (input.ManagerReply is not null) item.ManagerReply = Clean(input.ManagerReply);
        item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct);
        return Results.Ok(await ReviewDtos(scope.Reviews().Where(r => r.Id == id)).SingleAsync(ct));
    }

    private static async Task<IResult> ReplyToReview(Guid id, ManagementReplyInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!Text(input.ManagerReply, 2000)) return Invalid("A reply must have at most 2000 characters.");
        var item = await scope.Reviews().SingleOrDefaultAsync(r => r.Id == id, ct);
        if (item is null) return Missing();
        if (await EnsureActivePlanForBusinessAsync(db, scope, item.BusinessId, ct) is { } planErr) return planErr;
        item.ManagerReply = Clean(input.ManagerReply);
        if (item.Status == ReviewStatus.Pending) item.Status = ReviewStatus.Published;
        item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct);
        return Results.Ok(await ReviewDtos(scope.Reviews().Where(r => r.Id == id)).SingleAsync(ct));
    }

    private static async Task<IResult> SetReviewActive(Guid id, ManagementActiveInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await scope.Reviews().SingleOrDefaultAsync(r => r.Id == id, ct);
        if (item is null) return Missing();
        item.DeletedAt = input.Active ? null : DateTimeOffset.UtcNow; item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct);
        return Results.Ok(await ReviewDtos(scope.Reviews().Where(r => r.Id == id)).SingleAsync(ct));
    }
    private static async Task<IResult> DeleteReview(Guid id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await scope.Reviews().SingleOrDefaultAsync(r => r.Id == id, ct);
        if (item is null) return Missing();
        item.DeletedAt = DateTimeOffset.UtcNow; item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct); return Results.NoContent();
    }

    private static IQueryable<ManagementCustomerReviewDto> CustomerReviewDtos(IQueryable<CustomerReview> query) => query.Select(r =>
        new ManagementCustomerReviewDto(r.Id, r.AppointmentId, r.BusinessId, r.Appointment.BranchId, r.CustomerId, r.AuthorId, r.Rating, r.Comment, r.Customer.DisplayName, r.Author.DisplayName, r.CreatedAt));

    private static Task<IResult> ListCustomerReviews(ApiScope scope, CancellationToken ct, Guid? businessId = null, Guid? branchId = null, Guid? customerId = null, int page = 1, int pageSize = 25)
    {
        var query = scope.CustomerReviews();
        if (businessId is Guid business) query = query.Where(r => r.BusinessId == business);
        if (branchId is Guid branch) query = query.Where(r => r.Appointment.BranchId == branch);
        if (customerId is Guid customer) query = query.Where(r => r.CustomerId == customer);
        return Page(CustomerReviewDtos(query.OrderByDescending(r => r.CreatedAt).ThenBy(r => r.Id)), page, pageSize, ct);
    }

    private static Task<IResult> PendingCustomerReviews(AppDbContext db, ApiScope scope, CancellationToken ct, int page = 1, int pageSize = 25)
    {
        var query = scope.Appointments().Where(a => a.Status == AppointmentStatus.Completed && scope.Branches(true).Any(b => b.Id == a.BranchId) &&
            !db.CustomerReviews.IgnoreQueryFilters().Any(r => r.AppointmentId == a.Id));
        return Page(AppointmentDtos(query.OrderByDescending(a => a.StartsAt).ThenBy(a => a.Id)), page, pageSize, ct);
    }

    private static bool ValidEvaluation(ManagementCustomerReviewInput input) => input.Rating is >= 1 and <= 5 && Text(input.Comment, 2000);

    private static async Task<IResult> CreateCustomerReview(ManagementCustomerReviewInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!ValidEvaluation(input)) return Invalid("Rating must be 1 to 5 and the comment at most 2000 characters.");
        var appointment = await scope.Appointments().Include(a => a.Branch).SingleOrDefaultAsync(a => a.Id == input.AppointmentId && a.Status == AppointmentStatus.Completed, ct);
        if (appointment is null || !await scope.CanManageBranch(appointment.BranchId)) return Missing();
        if (await db.CustomerReviews.IgnoreQueryFilters().AnyAsync(r => r.AppointmentId == appointment.Id, ct)) return Conflict("This appointment already has a customer evaluation.");
        var item = new CustomerReview { AppointmentId = appointment.Id, BusinessId = appointment.Branch.BusinessId, CustomerId = appointment.CustomerId,
            AuthorId = scope.UserId, Rating = input.Rating, Comment = Clean(input.Comment) };
        db.CustomerReviews.Add(item); await db.SaveChangesAsync(ct);
        return Results.Created($"/api/v1/admin/customer-reviews/{item.Id}", await CustomerReviewDtos(scope.CustomerReviews().Where(r => r.Id == item.Id)).SingleAsync(ct));
    }

    private static async Task<IResult> UpdateCustomerReview(Guid id, ManagementCustomerReviewInput input, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        if (!ValidEvaluation(input)) return Invalid("Rating must be 1 to 5 and the comment at most 2000 characters.");
        var item = await scope.CustomerReviews().SingleOrDefaultAsync(r => r.Id == id, ct);
        if (item is null) return Missing();
        if (item.AppointmentId != input.AppointmentId) return Invalid("An evaluation cannot be moved to another appointment.");
        item.Rating = input.Rating; item.Comment = Clean(input.Comment); item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct);
        return Results.Ok(await CustomerReviewDtos(scope.CustomerReviews().Where(r => r.Id == id)).SingleAsync(ct));
    }

    private static async Task<IResult> DeleteCustomerReview(Guid id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var item = await scope.CustomerReviews().SingleOrDefaultAsync(r => r.Id == id, ct);
        if (item is null) return Missing();
        db.CustomerReviews.Remove(item); await db.SaveChangesAsync(ct); return Results.NoContent();
    }

    private static IQueryable<ManagementCatalogDto> CatalogDtos(IQueryable<ServiceCatalogItem> query) => query.Select(c =>
        new ManagementCatalogDto(c.Id, c.Name, c.Slug, c.Category, c.Description, c.SuggestedDurationMinutes, c.IsPublished, c.IsPublished && c.DeletedAt == null,
            c.BusinessServices.Where(bs => bs.DeletedAt == null).Select(bs => bs.BusinessId).Distinct().Count()));
    private static ManagementCatalogDto CatalogDto(ServiceCatalogItem c) => new(c.Id, c.Name, c.Slug, c.Category, c.Description, c.SuggestedDurationMinutes, c.IsPublished, c.IsPublished && c.DeletedAt == null,
        c.BusinessServices != null ? c.BusinessServices.Where(bs => bs.DeletedAt == null).Select(bs => bs.BusinessId).Distinct().Count() : 0);

    private static Task<IResult> ListCatalog(AppDbContext db, CancellationToken ct, string? q = null, string? category = null, bool includeInactive = true, int page = 1, int pageSize = 25)
    {
        var query = includeInactive ? db.ServiceCatalogItems.IgnoreQueryFilters() : db.ServiceCatalogItems;
        if (!string.IsNullOrWhiteSpace(q)) query = query.Where(c => c.Name.Contains(q) || c.Slug.Contains(q));
        if (!string.IsNullOrWhiteSpace(category)) query = query.Where(c => c.Category == category);
        return Page(CatalogDtos(query.OrderBy(c => c.Category).ThenBy(c => c.Name).ThenBy(c => c.Id)), page, pageSize, ct);
    }

    private static async Task<IResult> GetCatalog(Guid id, AppDbContext db, CancellationToken ct)
    {
        var item = await CatalogDtos(db.ServiceCatalogItems.IgnoreQueryFilters().Where(c => c.Id == id)).SingleOrDefaultAsync(ct);
        return item is null ? Missing() : Results.Ok(item);
    }

    private static bool ValidCatalog(ManagementCatalogInput input) => Text(input.Name, 200, true) && Text(input.Slug, 100, true) &&
        Regex.IsMatch(input.Slug ?? "", "^[a-z0-9]+(-[a-z0-9]+)*$") && Text(input.Category, 100, true) && Text(input.Description, 5000) && input.SuggestedDurationMinutes is >= 5 and <= 1440;

    private static void ApplyCatalog(ServiceCatalogItem item, ManagementCatalogInput input)
    {
        item.Name = Clean(input.Name); item.Slug = Clean(input.Slug); item.Category = Clean(input.Category); item.Description = Clean(input.Description);
        item.SuggestedDurationMinutes = input.SuggestedDurationMinutes; item.IsPublished = input.IsPublished; item.UpdatedAt = DateTimeOffset.UtcNow;
    }

    private static async Task<IResult> CreateCatalog(ManagementCatalogInput input, AppDbContext db, CancellationToken ct)
    {
        if (!ValidCatalog(input)) return Invalid("Provide name, lowercase URL slug, category and a duration from 5 to 1440 minutes.");
        if (await db.ServiceCatalogItems.IgnoreQueryFilters().AnyAsync(c => c.Slug == Clean(input.Slug), ct)) return Conflict("The catalog slug is already in use.");
        var item = new ServiceCatalogItem { Name = Clean(input.Name) }; ApplyCatalog(item, input); db.ServiceCatalogItems.Add(item); await db.SaveChangesAsync(ct);
        return Results.Created($"/api/v1/platform/catalog/{item.Id}", CatalogDto(item));
    }

    private static async Task<IResult> UpdateCatalog(Guid id, ManagementCatalogInput input, AppDbContext db, CancellationToken ct)
    {
        if (!ValidCatalog(input)) return Invalid("Provide name, lowercase URL slug, category and a duration from 5 to 1440 minutes.");
        var item = await db.ServiceCatalogItems.IgnoreQueryFilters().SingleOrDefaultAsync(c => c.Id == id, ct);
        if (item is null) return Missing();
        if (await db.ServiceCatalogItems.IgnoreQueryFilters().AnyAsync(c => c.Id != id && c.Slug == Clean(input.Slug), ct)) return Conflict("The catalog slug is already in use.");
        ApplyCatalog(item, input); await db.SaveChangesAsync(ct); return Results.Ok(CatalogDto(item));
    }

    private static async Task<IResult> SetCatalogActive(Guid id, ManagementActiveInput input, AppDbContext db, CancellationToken ct)
    {
        var item = await db.ServiceCatalogItems.IgnoreQueryFilters().SingleOrDefaultAsync(c => c.Id == id, ct);
        if (item is null) return Missing();
        item.DeletedAt = null; item.IsPublished = input.Active; item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct); return Results.Ok(CatalogDto(item));
    }
    private static Task<IResult> DeleteCatalog(Guid id, AppDbContext db, CancellationToken ct) => SetCatalogActive(id, new(false), db, ct);

    private static IQueryable<ManagementCategoryDto> CategoryDtos(IQueryable<CategoryDefinition> query) => query.Select(c =>
        new ManagementCategoryDto(c.Id, c.Name, c.Kind.ToString(), c.SortOrder, c.IsActive && c.DeletedAt == null));

    private static Task<IResult> ListCategories(AppDbContext db, CancellationToken ct, string? kind = null, bool includeInactive = true, int page = 1, int pageSize = 25)
    {
        var query = includeInactive ? db.CategoryDefinitions.IgnoreQueryFilters() : db.CategoryDefinitions.Where(c => c.IsActive);
        if (kind is not null)
        {
            if (!StrictEnum<CategoryKind>(kind, out var parsed)) return Task.FromResult(Invalid("The category kind must be Business or Service."));
            query = query.Where(c => c.Kind == parsed);
        }
        return Page(CategoryDtos(query.OrderBy(c => c.Kind).ThenBy(c => c.SortOrder).ThenBy(c => c.Name).ThenBy(c => c.Id)), page, pageSize, ct);
    }

    private static async Task<IResult> CreateCategory(ManagementCategoryInput input, AppDbContext db, CancellationToken ct)
    {
        if (!Text(input.Name, 100, true) || !StrictEnum<CategoryKind>(input.Kind, out var kind) || input.SortOrder is < 0 or > 100000)
            return Invalid("Provide a category name, Business or Service kind, and a nonnegative sort order.");
        if (await db.CategoryDefinitions.IgnoreQueryFilters().AnyAsync(c => c.Kind == kind && c.Name == Clean(input.Name), ct)) return Conflict("This category already exists for the selected kind.");
        var item = new CategoryDefinition { Name = Clean(input.Name), Kind = kind, SortOrder = input.SortOrder, IsActive = input.IsActive };
        db.CategoryDefinitions.Add(item); await db.SaveChangesAsync(ct);
        return Results.Created($"/api/v1/platform/categories/{item.Id}", new ManagementCategoryDto(item.Id, item.Name, item.Kind.ToString(), item.SortOrder, item.IsActive));
    }

    private static async Task<IResult> UpdateCategory(Guid id, ManagementCategoryInput input, AppDbContext db, CancellationToken ct)
    {
        if (!Text(input.Name, 100, true) || !StrictEnum<CategoryKind>(input.Kind, out var kind) || input.SortOrder is < 0 or > 100000)
            return Invalid("Provide a category name, Business or Service kind, and a nonnegative sort order.");
        var item = await db.CategoryDefinitions.IgnoreQueryFilters().SingleOrDefaultAsync(c => c.Id == id, ct);
        if (item is null) return Missing();
        if (kind != item.Kind) return Invalid("The kind of an existing category cannot be changed.");
        var name = Clean(input.Name);
        if (await db.CategoryDefinitions.IgnoreQueryFilters().AnyAsync(c => c.Id != id && c.Kind == kind && c.Name == name, ct)) return Conflict("This category already exists for the selected kind.");
        var oldName = item.Name;
        await using var transaction = await db.Database.BeginTransactionAsync(ct);
        if (oldName != name)
        {
            if (kind == CategoryKind.Business) await db.Businesses.IgnoreQueryFilters().Where(b => b.Category == oldName).ExecuteUpdateAsync(s => s.SetProperty(b => b.Category, name), ct);
            else await db.ServiceCatalogItems.IgnoreQueryFilters().Where(c => c.Category == oldName).ExecuteUpdateAsync(s => s.SetProperty(c => c.Category, name), ct);
        }
        item.Name = name; item.SortOrder = input.SortOrder; item.IsActive = input.IsActive; item.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct); await transaction.CommitAsync(ct);
        return Results.Ok(new ManagementCategoryDto(item.Id, item.Name, item.Kind.ToString(), item.SortOrder, item.IsActive && item.DeletedAt == null));
    }

    private static async Task<IResult> SetCategoryActive(Guid id, ManagementActiveInput input, AppDbContext db, CancellationToken ct)
    {
        var item = await db.CategoryDefinitions.IgnoreQueryFilters().SingleOrDefaultAsync(c => c.Id == id, ct);
        if (item is null) return Missing();
        item.DeletedAt = null; item.IsActive = input.Active; item.UpdatedAt = DateTimeOffset.UtcNow; await db.SaveChangesAsync(ct);
        return Results.Ok(new ManagementCategoryDto(item.Id, item.Name, item.Kind.ToString(), item.SortOrder, item.IsActive));
    }
    private static Task<IResult> DeleteCategory(Guid id, AppDbContext db, CancellationToken ct) => SetCategoryActive(id, new(false), db, ct);

    private static IQueryable<ManagementUserDto> UserDtos(IQueryable<AppUser> query, AppDbContext db)
    {
        var now = DateTimeOffset.UtcNow;
        return query.Select(u => new ManagementUserDto(u.Id, u.DisplayName, u.Email, u.PhoneNumber, !u.LockoutEnabled || u.LockoutEnd == null || u.LockoutEnd <= now,
            db.UserRoles.Where(ur => ur.UserId == u.Id).Join(db.Roles, ur => ur.RoleId, r => r.Id, (ur, r) => r.Name!).OrderBy(r => r).ToArray()));
    }

    private static Task<IResult> ListUsers(AppDbContext db, CancellationToken ct, string? q = null, string? role = null, bool? active = null, int page = 1, int pageSize = 25)
    {
        var query = db.Users.AsQueryable();
        if (!string.IsNullOrWhiteSpace(q)) query = query.Where(u => u.DisplayName.Contains(q) || (u.Email != null && u.Email.Contains(q)) || (u.PhoneNumber != null && u.PhoneNumber.Contains(q)));
        if (role is not null)
        {
            if (!AppRoles.All.Contains(role)) return Task.FromResult(Invalid("The user role is invalid."));
            query = query.Where(u => db.UserRoles.Any(ur => ur.UserId == u.Id && db.Roles.Any(r => r.Id == ur.RoleId && r.Name == role)));
        }
        if (active is bool enabled)
        {
            var now = DateTimeOffset.UtcNow;
            query = enabled ? query.Where(u => !u.LockoutEnabled || u.LockoutEnd == null || u.LockoutEnd <= now) : query.Where(u => u.LockoutEnabled && u.LockoutEnd > now);
        }
        return Page(UserDtos(query.OrderBy(u => u.DisplayName).ThenBy(u => u.Id), db), page, pageSize, ct);
    }

    private static async Task<IResult> GetUser(Guid id, AppDbContext db, CancellationToken ct)
    {
        var item = await UserDtos(db.Users.Where(u => u.Id == id), db).SingleOrDefaultAsync(ct);
        return item is null ? Missing() : Results.Ok(item);
    }

    private static IResult IdentityError(IdentityResult result) => ApiResults.Error("identity_error", string.Join(" ", result.Errors.Select(e => e.Description).Distinct()));
    private static bool ValidUser(ManagementUserInput input) => Text(input.DisplayName, 100, true) &&
        (string.IsNullOrWhiteSpace(input.Email) || (Text(input.Email, 256) && new System.ComponentModel.DataAnnotations.EmailAddressAttribute().IsValid(input.Email))) &&
        UserInputValidation.TryNormalizeIranianMobile(input.PhoneNumber, out _);

    private static string TemporaryPassword()
    {
        const string alphabet = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        return "Bn" + new string(Enumerable.Range(0, 14).Select(_ => alphabet[RandomNumberGenerator.GetInt32(alphabet.Length)]).ToArray()) + "@7";
    }

    private static async Task<IResult> CreateUser(ManagementUserInput input, AppDbContext db, UserManager<AppUser> users, CancellationToken ct)
    {
        if (!ValidUser(input) || !ValidGlobalRoles([input.Role])) return Invalid("Provide a name, valid Iranian mobile number and a Customer or PlatformAdmin global role. Team roles require branch membership.");
        string? email = string.IsNullOrWhiteSpace(input.Email) ? null : Clean(input.Email);
        if (email is not null && await users.FindByEmailAsync(email) is not null) return Conflict("The email is already registered.");
        UserInputValidation.TryNormalizeIranianMobile(input.PhoneNumber, out var phone);
        if (await users.Users.AnyAsync(u => u.PhoneNumber == phone || u.UserName == phone, ct)) return Conflict("The mobile number is already registered.");
        var user = new AppUser { UserName = email ?? phone, Email = email, DisplayName = Clean(input.DisplayName), PhoneNumber = phone, EmailConfirmed = email is not null };
        var password = TemporaryPassword();
        await using var transaction = await db.Database.BeginTransactionAsync(ct);
        var result = await users.CreateAsync(user, password);
        if (!result.Succeeded) return IdentityError(result);
        result = await users.AddToRoleAsync(user, input.Role);
        if (!result.Succeeded) return IdentityError(result);
        await transaction.CommitAsync(ct);
        return Results.Created($"/api/v1/platform/users/{user.Id}", new ManagementCreatedUserDto(user.Id, user.DisplayName, user.Email, user.PhoneNumber, password));
    }

    private static async Task<IResult> UpdateUser(Guid id, ManagementUserInput input, AppDbContext db, UserManager<AppUser> users, CancellationToken ct)
    {
        if (!ValidUser(input)) return Invalid("Provide a name, valid email and Iranian mobile number.");
        var user = await users.FindByIdAsync(id.ToString());
        if (user is null) return Missing();
        var existing = await users.FindByEmailAsync(Clean(input.Email));
        if (existing is not null && existing.Id != id) return Conflict("The email is already registered.");
        UserInputValidation.TryNormalizeIranianMobile(input.PhoneNumber, out var phone);
        user.DisplayName = Clean(input.DisplayName); user.Email = Clean(input.Email); user.UserName = user.Email; user.PhoneNumber = phone;
        var result = await users.UpdateAsync(user);
        if (!result.Succeeded) return IdentityError(result);
        result = await users.UpdateSecurityStampAsync(user);
        return result.Succeeded ? await GetUser(id, db, ct) : IdentityError(result);
    }

    private static async Task<IResult> SetUserRoles(Guid id, ManagementRolesInput input, AppDbContext db, ApiScope scope, UserManager<AppUser> users, CancellationToken ct)
    {
        if (!ValidGlobalRoles(input.Roles)) return Invalid("Only Customer and PlatformAdmin are global grants. Manage Owner, Manager and Staff through branch memberships.");
        var target = input.Roles.Distinct().ToArray();
        if (id == scope.UserId && !target.Contains(AppRoles.PlatformAdmin)) return Conflict("You cannot remove your own platform administrator role.");
        return await Atomic(db, async () =>
        {
            var user = await users.FindByIdAsync(id.ToString());
            if (user is null) return Missing();
            var current = await users.GetRolesAsync(user);
            if (current.Contains(AppRoles.PlatformAdmin) && !target.Contains(AppRoles.PlatformAdmin) &&
                !HasOtherActivePlatformAdmin(await users.GetUsersInRoleAsync(AppRoles.PlatformAdmin), id, DateTimeOffset.UtcNow))
                return Conflict("The last active platform administrator cannot be removed.");
            var add = target.Except(current).ToArray();
            var remove = current.Where(r => r is AppRoles.Customer or AppRoles.PlatformAdmin).Except(target).ToArray();
            var result = add.Length == 0 ? IdentityResult.Success : await users.AddToRolesAsync(user, add);
            if (!result.Succeeded) return IdentityError(result);
            result = remove.Length == 0 ? IdentityResult.Success : await users.RemoveFromRolesAsync(user, remove);
            if (!result.Succeeded) return IdentityError(result);
            await TeamRoleSync.SyncAsync(users, db, user);
            result = await users.UpdateSecurityStampAsync(user);
            return result.Succeeded ? await GetUser(id, db, ct) : IdentityError(result);
        }, ct);
    }

    private static async Task<IResult> SetUserActive(Guid id, ManagementActiveInput input, AppDbContext db, ApiScope scope, UserManager<AppUser> users, CancellationToken ct)
    {
        if (!input.Active && id == scope.UserId) return Conflict("You cannot disable your own account.");
        return await Atomic(db, async () =>
        {
            var user = await users.FindByIdAsync(id.ToString());
            if (user is null) return Missing();
            if (!input.Active && await users.IsInRoleAsync(user, AppRoles.PlatformAdmin) &&
                !HasOtherActivePlatformAdmin(await users.GetUsersInRoleAsync(AppRoles.PlatformAdmin), id, DateTimeOffset.UtcNow))
                return Conflict("The last active platform administrator cannot be disabled.");
            user.LockoutEnabled = true; user.LockoutEnd = input.Active ? null : DateTimeOffset.MaxValue;
            var result = await users.UpdateAsync(user);
            if (!result.Succeeded) return IdentityError(result);
            result = await users.UpdateSecurityStampAsync(user);
            return result.Succeeded ? await GetUser(id, db, ct) : IdentityError(result);
        }, ct);
    }

    private static async Task<IResult> ResetUserPassword(Guid id, AppDbContext db, UserManager<AppUser> users, CancellationToken ct)
    {
        var user = await users.FindByIdAsync(id.ToString());
        if (user is null) return Missing();
        var password = TemporaryPassword(); var token = await users.GeneratePasswordResetTokenAsync(user);
        var result = await users.ResetPasswordAsync(user, token, password);
        if (!result.Succeeded) return IdentityError(result);

        var pendingRequests = await db.PasswordResetRequests
            .Where(r => r.Status == PasswordResetRequestStatus.Pending &&
                        (r.UserId == user.Id || r.Identifier == user.PhoneNumber || r.Identifier == user.Email || r.Identifier == user.UserName))
            .ToListAsync(ct);
        foreach (var pr in pendingRequests)
        {
            pr.Status = PasswordResetRequestStatus.Resolved;
            pr.ResolvedAt = DateTimeOffset.UtcNow;
            pr.AdminNote = "ریست رمز موقت توسط مدیر سامانه انجام شد.";
        }
        if (pendingRequests.Count > 0) await db.SaveChangesAsync(ct);

        return Results.Ok(new { userId = user.Id, temporaryPassword = password });
    }

    private static PasswordResetRequestDto ToPasswordResetDto(PasswordResetRequest r, AppUser? user) => new(
        r.Id,
        r.UserId,
        user?.DisplayName,
        user?.Email,
        user?.PhoneNumber,
        r.Identifier,
        r.ContactInfo,
        r.Status.ToString(),
        r.CreatedAt,
        r.ResolvedAt,
        r.AdminNote);

    private static async Task<IResult> ListPasswordResetRequests(AppDbContext db, CancellationToken ct, string? status = null, string? q = null, int page = 1, int pageSize = 50)
    {
        var query = db.PasswordResetRequests.AsNoTracking().Include(r => r.User).AsQueryable();
        if (!string.IsNullOrWhiteSpace(status) && Enum.TryParse<PasswordResetRequestStatus>(status, true, out var st))
            query = query.Where(r => r.Status == st);
        if (!string.IsNullOrWhiteSpace(q))
        {
            var term = q.Trim();
            query = query.Where(r =>
                r.Identifier.Contains(term) ||
                (r.ContactInfo != null && r.ContactInfo.Contains(term)) ||
                (r.User != null && (
                    r.User.DisplayName.Contains(term) ||
                    (r.User.Email != null && r.User.Email.Contains(term)) ||
                    (r.User.PhoneNumber != null && r.User.PhoneNumber.Contains(term)))));
        }

        var (p, size) = ApiResults.Pagination(page, pageSize);
        var total = await query.CountAsync(ct);
        var items = await query
            .OrderByDescending(r => r.CreatedAt)
            .Skip((p - 1) * size)
            .Take(size)
            .Select(r => new PasswordResetRequestDto(
                r.Id,
                r.UserId,
                r.User != null ? r.User.DisplayName : null,
                r.User != null ? r.User.Email : null,
                r.User != null ? r.User.PhoneNumber : null,
                r.Identifier,
                r.ContactInfo,
                r.Status.ToString(),
                r.CreatedAt,
                r.ResolvedAt,
                r.AdminNote))
            .ToListAsync(ct);

        return Results.Ok(new ApiPage<PasswordResetRequestDto>(items, p, size, total));
    }

    private static async Task<IResult> ResolvePasswordResetRequest(Guid id, AppDbContext db, UserManager<AppUser> users, CancellationToken ct)
    {
        var req = await db.PasswordResetRequests.Include(r => r.User).SingleOrDefaultAsync(r => r.Id == id, ct);
        if (req is null) return Missing();
        if (req.Status != PasswordResetRequestStatus.Pending)
            return Conflict("این درخواست قبلاً تعیین وضعیت شده است.");

        AppUser? user = null;
        if (req.UserId.HasValue)
            user = await users.FindByIdAsync(req.UserId.Value.ToString());

        if (user is null && !string.IsNullOrWhiteSpace(req.Identifier))
        {
            var identifier = req.Identifier.Trim();
            if (UserInputValidation.TryNormalizeIranianMobile(identifier, out var phone))
                user = await users.Users.FirstOrDefaultAsync(u => u.PhoneNumber == phone || u.UserName == phone, ct);
            else if (new System.ComponentModel.DataAnnotations.EmailAddressAttribute().IsValid(identifier))
                user = await users.FindByEmailAsync(identifier)
                    ?? await users.Users.FirstOrDefaultAsync(u => u.UserName == identifier, ct);
            else
                user = await users.FindByNameAsync(identifier);
        }

        if (user is null)
            return ApiResults.Error("user_not_found", "کاربر متناظر با این درخواست پیدا نشد. می‌توانید درخواست را رد کنید.", StatusCodes.Status404NotFound);

        var password = TemporaryPassword();
        var token = await users.GeneratePasswordResetTokenAsync(user);
        var result = await users.ResetPasswordAsync(user, token, password);
        if (!result.Succeeded) return IdentityError(result);

        // رفع قفل احتمالی حساب پس از بازنشانی رمز عبور توسط مدیر
        await users.SetLockoutEndDateAsync(user, null);
        await users.ResetAccessFailedCountAsync(user);

        req.Status = PasswordResetRequestStatus.Resolved;
        req.ResolvedAt = DateTimeOffset.UtcNow;
        req.AdminNote = "رمز موقت توسط مدیر سامانه صادر شد.";
        req.UserId = user.Id;
        await db.SaveChangesAsync(ct);

        return Results.Ok(new
        {
            request = ToPasswordResetDto(req, user),
            userId = user.Id,
            temporaryPassword = password,
        });
    }

    private static async Task<IResult> RejectPasswordResetRequest(Guid id, AppDbContext db, CancellationToken ct)
    {
        var req = await db.PasswordResetRequests.Include(r => r.User).SingleOrDefaultAsync(r => r.Id == id, ct);
        if (req is null) return Missing();
        if (req.Status != PasswordResetRequestStatus.Pending)
            return Conflict("این درخواست قبلاً تعیین وضعیت شده است.");

        req.Status = PasswordResetRequestStatus.Rejected;
        req.ResolvedAt = DateTimeOffset.UtcNow;
        req.AdminNote = "درخواست توسط مدیر سامانه رد شد.";
        await db.SaveChangesAsync(ct);

        return Results.Ok(ToPasswordResetDto(req, req.User));
    }

    private static async Task<IResult> GetPlatformPricing(AppDbContext db, CancellationToken ct)
    {
        var p = await db.GetPlatformPricingAsync(ct);
        return Results.Ok(new PlatformPricingDto(
            p.BaseBusinessPrice, p.ExtraBranchPrice, p.CardNumber, p.Iban, p.AccountHolder, p.PaymentInstructions, p.BankName, p.AccountNumber,
            DiscountPercent3Months: p.DiscountPercent3Months,
            DiscountPercent6Months: p.DiscountPercent6Months,
            DiscountPercent12Months: p.DiscountPercent12Months));
    }

    private static async Task<IResult> UpdatePlatformPricing(PlatformPricingInput input, AppDbContext db, CancellationToken ct)
    {
        if (input.BaseBusinessPrice < 0 || input.ExtraBranchPrice < 0)
            return ApiResults.Error("invalid_input", "مبالغ تعرفه نمی‌توانند منفی باشند.");
        var p = await db.GetPlatformPricingAsync(ct);
        p.BaseBusinessPrice = input.BaseBusinessPrice;
        p.ExtraBranchPrice = input.ExtraBranchPrice;
        p.CardNumber = input.CardNumber?.Trim() ?? "";
        p.Iban = input.Iban?.Trim() ?? "";
        p.AccountHolder = input.AccountHolder?.Trim() ?? "";
        p.PaymentInstructions = input.PaymentInstructions?.Trim() ?? "";
        if (!string.IsNullOrWhiteSpace(input.BankName)) p.BankName = input.BankName.Trim();
        if (!string.IsNullOrWhiteSpace(input.AccountNumber)) p.AccountNumber = input.AccountNumber.Trim();
        p.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Results.Ok(new PlatformPricingDto(
            p.BaseBusinessPrice, p.ExtraBranchPrice, p.CardNumber, p.Iban, p.AccountHolder, p.PaymentInstructions, p.BankName, p.AccountNumber,
            DiscountPercent3Months: p.DiscountPercent3Months,
            DiscountPercent6Months: p.DiscountPercent6Months,
            DiscountPercent12Months: p.DiscountPercent12Months));
    }

    private static async Task<IResult> GetPlatformSettings(AppDbContext db, CancellationToken ct)
    {
        var p = await db.GetPlatformPricingAsync(ct);
        return Results.Ok(new PlatformSettingsDto(
            p.BaseBusinessPrice, p.ExtraBranchPrice, p.CardNumber, p.Iban, p.AccountHolder, p.PaymentInstructions,
            p.Address, p.Latitude, p.Longitude, p.Phone, p.SupportPhone, p.Mobile, p.Email, p.InfoEmail,
            p.BankName, p.AccountNumber, p.WorkingHoursWeekdays, p.WorkingHoursThursdays, p.WorkingHoursHolidays,
            p.Telegram, p.Instagram, p.Eitaa, p.Twitter, p.Bale, p.Rubika, p.WhatsApp, p.LinkedIn, p.Aparat,
            p.CafeBazaarUrl, p.MyketUrl, p.DirectApkUrl,
            p.DiscountPercent3Months, p.DiscountPercent6Months, p.DiscountPercent12Months
        ));
    }

    private static async Task<IResult> UpdatePlatformSettings(PlatformSettingsInput input, AppDbContext db, CancellationToken ct)
    {
        if (input.BaseBusinessPrice < 0 || input.ExtraBranchPrice < 0)
            return ApiResults.Error("invalid_input", "مبالغ تعرفه نمی‌توانند منفی باشند.");
        var p = await db.GetPlatformPricingAsync(ct);
        p.BaseBusinessPrice = input.BaseBusinessPrice;
        p.ExtraBranchPrice = input.ExtraBranchPrice;
        p.CardNumber = input.CardNumber?.Trim() ?? "";
        p.Iban = input.Iban?.Trim() ?? "";
        p.AccountHolder = input.AccountHolder?.Trim() ?? "";
        p.PaymentInstructions = input.PaymentInstructions?.Trim() ?? "";
        p.Address = input.Address?.Trim() ?? "";
        p.Latitude = input.Latitude;
        p.Longitude = input.Longitude;
        p.Phone = input.Phone?.Trim() ?? "";
        p.SupportPhone = input.SupportPhone?.Trim() ?? "";
        p.Mobile = input.Mobile?.Trim() ?? "";
        p.Email = input.Email?.Trim() ?? "";
        p.InfoEmail = input.InfoEmail?.Trim() ?? "";
        p.BankName = input.BankName?.Trim() ?? "";
        p.AccountNumber = input.AccountNumber?.Trim() ?? "";
        p.WorkingHoursWeekdays = input.WorkingHoursWeekdays?.Trim() ?? "";
        p.WorkingHoursThursdays = input.WorkingHoursThursdays?.Trim() ?? "";
        p.WorkingHoursHolidays = input.WorkingHoursHolidays?.Trim() ?? "";
        p.Telegram = input.Telegram?.Trim() ?? "";
        p.Instagram = input.Instagram?.Trim() ?? "";
        p.Eitaa = input.Eitaa?.Trim() ?? "";
        p.Twitter = input.Twitter?.Trim() ?? "";
        p.Bale = input.Bale?.Trim() ?? "";
        p.Rubika = input.Rubika?.Trim() ?? "";
        p.WhatsApp = input.WhatsApp?.Trim() ?? "";
        p.LinkedIn = input.LinkedIn?.Trim() ?? "";
        p.Aparat = input.Aparat?.Trim() ?? "";
        p.CafeBazaarUrl = input.CafeBazaarUrl?.Trim() ?? "";
        p.MyketUrl = input.MyketUrl?.Trim() ?? "";
        p.DirectApkUrl = input.DirectApkUrl?.Trim() ?? "";
        p.DiscountPercent3Months = Math.Clamp(input.DiscountPercent3Months, 0, 100);
        p.DiscountPercent6Months = Math.Clamp(input.DiscountPercent6Months, 0, 100);
        p.DiscountPercent12Months = Math.Clamp(input.DiscountPercent12Months, 0, 100);
        p.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Results.Ok(new PlatformSettingsDto(
            p.BaseBusinessPrice, p.ExtraBranchPrice, p.CardNumber, p.Iban, p.AccountHolder, p.PaymentInstructions,
            p.Address, p.Latitude, p.Longitude, p.Phone, p.SupportPhone, p.Mobile, p.Email, p.InfoEmail,
            p.BankName, p.AccountNumber, p.WorkingHoursWeekdays, p.WorkingHoursThursdays, p.WorkingHoursHolidays,
            p.Telegram, p.Instagram, p.Eitaa, p.Twitter, p.Bale, p.Rubika, p.WhatsApp, p.LinkedIn, p.Aparat,
            p.CafeBazaarUrl, p.MyketUrl, p.DirectApkUrl,
            p.DiscountPercent3Months, p.DiscountPercent6Months, p.DiscountPercent12Months
        ));
    }

    public static BusinessRequestDto ToBusinessRequestDto(BusinessRequest r, string? userName = null, string? userEmail = null, string? userPhone = null)
    {
        var branches = r.GetAdditionalBranches().Select(b => new RequestedBranchDto(b.Name, b.Address)).ToArray();
        var hasReceipt = r.ReceiptImageData != null && r.ReceiptImageData.Length > 0;
        return new(
            r.Id,
            r.UserId,
            userName ?? r.User?.DisplayName ?? "",
            userEmail ?? r.User?.Email,
            userPhone ?? r.User?.PhoneNumber ?? r.ContactPhone,
            r.BusinessName,
            r.Category,
            r.City,
            r.Description,
            r.ContactPhone,
            r.FirstBranchName,
            r.FirstBranchAddress,
            branches,
            r.BasePrice,
            r.ExtraBranchPrice,
            r.TotalBranchesCount,
            r.TotalFee,
            hasReceipt,
            r.ReceiptTrackingCode,
            r.ReceiptUploadedAt,
            r.Status.ToString(),
            r.ReviewNote,
            r.ApprovedBusinessId,
            r.CreatedAt,
            hasReceipt ? $"/media/receipt/{r.Id}?v={r.UpdatedAt.Ticks}" : null,
            r.PlanType,
            r.PlanDurationMonths,
            r.DiscountPercent
        );
    }

    private static async Task<IResult> ApproveBranch(Guid id, AppDbContext db, CancellationToken ct)
    {
        var item = await db.Branches.IgnoreQueryFilters().Include(b => b.Business).SingleOrDefaultAsync(b => b.Id == id, ct);
        if (item is null) return Missing();
        item.IsApproved = true;
        item.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Results.Ok(BranchDto(item));
    }

    private static async Task<IResult> ListBusinessRequests(AppDbContext db, CancellationToken ct, string? status = null, string? q = null, int page = 1, int pageSize = 25)
    {
        var query = db.BusinessRequests.Include(r => r.User).AsQueryable();
        if (!string.IsNullOrWhiteSpace(status) && Enum.TryParse<BusinessRequestStatus>(status, true, out var st))
            query = query.Where(r => r.Status == st);
        if (!string.IsNullOrWhiteSpace(q))
            query = query.Where(r => r.BusinessName.Contains(q) || r.User.DisplayName.Contains(q) || (r.User.Email != null && r.User.Email.Contains(q)) || r.ContactPhone.Contains(q));
        var (p, size) = ApiResults.Pagination(page, pageSize);
        var total = await query.CountAsync(ct);
        var items = await query.OrderByDescending(r => r.CreatedAt).Skip((p - 1) * size).Take(size).Select(r => ToBusinessRequestDto(r, null, null, null)).ToListAsync(ct);
        return Results.Ok(new ApiPage<BusinessRequestDto>(items, p, size, total));
    }

    private static async Task<IResult> ApproveBusinessRequest(Guid id, HttpRequest httpRequest, AppDbContext db, UserManager<AppUser> users, CancellationToken ct)
    {
        ApproveBusinessRequestInput? input = null;
        if (httpRequest.ContentLength is > 0)
        {
            try { input = await httpRequest.ReadFromJsonAsync<ApproveBusinessRequestInput>(ct); } catch { }
        }

        return await Atomic(db, async () =>
        {
            var req = await db.BusinessRequests.Include(r => r.User).SingleOrDefaultAsync(r => r.Id == id, ct);
            if (req is null) return Missing();
            if (req.Status != BusinessRequestStatus.Pending) return Conflict("این درخواست قبلاً تعیین وضعیت شده است.");

            var now = DateTimeOffset.UtcNow;
            var planType = !string.IsNullOrWhiteSpace(input?.PlanType)
                ? input!.PlanType!.Trim()
                : (string.IsNullOrWhiteSpace(req.PlanType) ? "Trial7Days" : req.PlanType);
            var durationMonths = planType switch
            {
                "Monthly" => 1,
                "Quarterly" => 3,
                "SemiAnnual" => 6,
                "Annual" => 12,
                "Trial7Days" => 0,
                _ => req.PlanDurationMonths > 0 ? req.PlanDurationMonths : 1
            };
            req.PlanType = planType;
            req.PlanDurationMonths = durationMonths;

            if (req.ApprovedBusinessId.HasValue)
            {
                var existingBusiness = await db.Businesses.Include(b => b.Branches)
                    .FirstOrDefaultAsync(b => b.Id == req.ApprovedBusinessId.Value, ct);
                if (existingBusiness is not null)
                {
                    var baseDate = existingBusiness.PlanExpiresAt.HasValue && existingBusiness.PlanExpiresAt.Value > now
                        ? existingBusiness.PlanExpiresAt.Value
                        : now;
                    existingBusiness.PlanType = planType;
                    existingBusiness.PlanStartedAt ??= now;
                    existingBusiness.PlanExpiresAt = planType == "Trial7Days"
                        ? baseDate.AddDays(7)
                        : baseDate.AddMonths(durationMonths > 0 ? durationMonths : 1);
                    existingBusiness.UpdatedAt = now;

                    foreach (var br in existingBusiness.Branches)
                    {
                        br.PlanType = planType;
                        br.PlanStartedAt ??= existingBusiness.PlanStartedAt;
                        br.PlanExpiresAt = existingBusiness.PlanExpiresAt;
                        if (!br.DeletedAt.HasValue) br.IsActive = true;
                        br.UpdatedAt = now;
                    }

                    req.Status = BusinessRequestStatus.Approved;
                    req.UpdatedAt = now;
                    await db.SaveChangesAsync(ct);
                    return Results.Ok(ToBusinessRequestDto(req, null, null, null));
                }
            }

            var expiresAt = planType == "Trial7Days"
                ? now.AddDays(7)
                : now.AddMonths(durationMonths > 0 ? durationMonths : 1);

            var slug = "biz-" + Guid.NewGuid().ToString("N")[..12];
            var business = new Business
            {
                Name = req.BusinessName,
                Category = req.Category,
                City = req.City,
                Description = req.Description,
                Slug = slug,
                RequiresApproval = true,
                PlanType = planType,
                PlanStartedAt = now,
                PlanExpiresAt = expiresAt,
            };
            var branch = new Branch
            {
                Business = business,
                BusinessId = business.Id,
                Name = req.FirstBranchName,
                Address = req.FirstBranchAddress,
                OpenHour = 8,
                CloseHour = 20,
                IsApproved = true,
                IsActive = true,
                InviteCode = BranchInviteCode.Generate(),
                PlanType = planType,
                PlanStartedAt = now,
                PlanExpiresAt = expiresAt,
            };
            WeeklySchedule.Replace(branch, WeeklySchedule.Default());
            db.Businesses.Add(business);
            db.Branches.Add(branch);
            db.BranchMemberships.Add(new BranchMembership
            {
                Branch = branch,
                UserId = req.UserId,
                Role = AppRoles.Owner,
            });

            foreach (var extra in req.GetAdditionalBranches())
            {
                if (string.IsNullOrWhiteSpace(extra.Name)) continue;
                var extraBranch = new Branch
                {
                    Business = business,
                    BusinessId = business.Id,
                    Name = extra.Name.Trim(),
                    Address = extra.Address?.Trim() ?? "",
                    OpenHour = 8,
                    CloseHour = 20,
                    IsApproved = true,
                    IsActive = true,
                    InviteCode = BranchInviteCode.Generate(),
                    PlanType = planType,
                    PlanStartedAt = now,
                    PlanExpiresAt = expiresAt,
                };
                WeeklySchedule.Replace(extraBranch, WeeklySchedule.Default());
                db.Branches.Add(extraBranch);
                db.BranchMemberships.Add(new BranchMembership
                {
                    Branch = extraBranch,
                    UserId = req.UserId,
                    Role = AppRoles.Owner,
                });
            }

            req.Status = BusinessRequestStatus.Approved;
            req.ApprovedBusinessId = business.Id;
            req.UpdatedAt = now;

            await db.SaveChangesAsync(ct);
            if (req.User is not null)
            {
                await TeamRoleSync.SyncAsync(users, db, req.User);
            }

            return Results.Ok(ToBusinessRequestDto(req, null, null, null));
        }, ct);
    }

    private static async Task<IResult> RejectBusinessRequest(Guid id, ReviewBusinessRequestInput input, AppDbContext db, CancellationToken ct)
    {
        var req = await db.BusinessRequests.Include(r => r.User).SingleOrDefaultAsync(r => r.Id == id, ct);
        if (req is null) return Missing();
        if (req.Status != BusinessRequestStatus.Pending) return Conflict("این درخواست قبلاً تعیین وضعیت شده است.");

        req.Status = BusinessRequestStatus.Rejected;
        req.ReviewNote = input?.Note?.Trim();
        req.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Results.Ok(ToBusinessRequestDto(req, null, null, null));
    }
    private static async Task<IResult> UploadBusinessAvatar(Guid id, ImageUploadInput input, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        if (!await scope.CanManageBusiness(id)) return Denied();
        var biz = await db.Businesses.FirstOrDefaultAsync(b => b.Id == id, ct);
        if (biz is null) return Missing();
        if (string.IsNullOrWhiteSpace(input.Data)) { biz.AvatarData = null; biz.AvatarContentType = null; }
        else { try { biz.AvatarData = Convert.FromBase64String(input.Data); biz.AvatarContentType = input.ContentType ?? "image/jpeg"; } catch { return Invalid("Invalid image data."); } }
        biz.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { avatarUrl = biz.AvatarData != null ? $"/media/business/{id}/avatar" : null });
    }

    private static async Task<IResult> UploadBusinessHeader(Guid id, ImageUploadInput input, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        if (!await scope.CanManageBusiness(id)) return Denied();
        var biz = await db.Businesses.FirstOrDefaultAsync(b => b.Id == id, ct);
        if (biz is null) return Missing();
        if (string.IsNullOrWhiteSpace(input.Data)) { biz.HeaderData = null; biz.HeaderContentType = null; }
        else { try { biz.HeaderData = Convert.FromBase64String(input.Data); biz.HeaderContentType = input.ContentType ?? "image/jpeg"; } catch { return Invalid("Invalid image data."); } }
        biz.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { headerUrl = biz.HeaderData != null ? $"/media/business/{id}/header" : null });
    }

    private static async Task<IResult> ListBusinessGallery(Guid id, AppDbContext db, CancellationToken ct)
    {
        var items = await db.BusinessGalleryItems.AsNoTracking().Where(g => g.BusinessId == id).OrderBy(g => g.SortOrder).Select(g => new GalleryItemDto(g.Id, g.Caption, g.SortOrder, $"/media/business/gallery/{g.Id}")).ToListAsync(ct);
        return Results.Ok(items);
    }

    private static async Task<IResult> AddBusinessGalleryItem(Guid id, AddGalleryItemInput input, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        if (!await scope.CanManageBusiness(id)) return Denied();
        if (string.IsNullOrWhiteSpace(input.ImageBase64)) return Invalid("Image data is required.");
        byte[] bytes;
        try { bytes = Convert.FromBase64String(input.ImageBase64); } catch { return Invalid("Invalid image data."); }
        var item = new BusinessGalleryItem { BusinessId = id, Caption = input.Caption?.Trim(), SortOrder = input.SortOrder, ContentType = input.ContentType ?? "image/jpeg", ImageData = bytes };
        db.BusinessGalleryItems.Add(item);
        await db.SaveChangesAsync(ct);
        return Results.Ok(new GalleryItemDto(item.Id, item.Caption, item.SortOrder, $"/media/business/gallery/{item.Id}"));
    }

    private static async Task<IResult> DeleteBusinessGalleryItem(Guid id, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        var item = await db.BusinessGalleryItems.FirstOrDefaultAsync(g => g.Id == id, ct);
        if (item is null) return Missing();
        if (!await scope.CanManageBusiness(item.BusinessId)) return Denied();
        db.BusinessGalleryItems.Remove(item);
        await db.SaveChangesAsync(ct);
        return Results.NoContent();
    }

    private static async Task<IResult> UploadBranchAvatar(Guid id, ImageUploadInput input, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        if (!await scope.CanManageBranch(id)) return Denied();
        var branch = await db.Branches.FirstOrDefaultAsync(b => b.Id == id, ct);
        if (branch is null) return Missing();
        if (string.IsNullOrWhiteSpace(input.Data)) { branch.AvatarData = null; branch.AvatarContentType = null; }
        else { try { branch.AvatarData = Convert.FromBase64String(input.Data); branch.AvatarContentType = input.ContentType ?? "image/jpeg"; } catch { return Invalid("Invalid image data."); } }
        branch.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { avatarUrl = branch.AvatarData != null ? $"/media/branch/{id}/avatar" : null });
    }

    private static async Task<IResult> UploadBranchHeader(Guid id, ImageUploadInput input, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        if (!await scope.CanManageBranch(id)) return Denied();
        var branch = await db.Branches.FirstOrDefaultAsync(b => b.Id == id, ct);
        if (branch is null) return Missing();
        if (string.IsNullOrWhiteSpace(input.Data)) { branch.HeaderData = null; branch.HeaderContentType = null; }
        else { try { branch.HeaderData = Convert.FromBase64String(input.Data); branch.HeaderContentType = input.ContentType ?? "image/jpeg"; } catch { return Invalid("Invalid image data."); } }
        branch.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { headerUrl = branch.HeaderData != null ? $"/media/branch/{id}/header" : null });
    }

    private static async Task<IResult> ListBranchGallery(Guid id, AppDbContext db, CancellationToken ct)
    {
        var items = await db.BranchGalleryItems.AsNoTracking().Where(g => g.BranchId == id).OrderBy(g => g.SortOrder).Select(g => new GalleryItemDto(g.Id, g.Caption, g.SortOrder, $"/media/branch/gallery/{g.Id}")).ToListAsync(ct);
        return Results.Ok(items);
    }

    private static async Task<IResult> AddBranchGalleryItem(Guid id, AddGalleryItemInput input, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        if (!await scope.CanManageBranch(id)) return Denied();
        if (string.IsNullOrWhiteSpace(input.ImageBase64)) return Invalid("Image data is required.");
        byte[] bytes;
        try { bytes = Convert.FromBase64String(input.ImageBase64); } catch { return Invalid("Invalid image data."); }
        var item = new BranchGalleryItem { BranchId = id, Caption = input.Caption?.Trim(), SortOrder = input.SortOrder, ContentType = input.ContentType ?? "image/jpeg", ImageData = bytes };
        db.BranchGalleryItems.Add(item);
        await db.SaveChangesAsync(ct);
        return Results.Ok(new GalleryItemDto(item.Id, item.Caption, item.SortOrder, $"/media/branch/gallery/{item.Id}"));
    }

    private static async Task<IResult> DeleteBranchGalleryItem(Guid id, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        var item = await db.BranchGalleryItems.FirstOrDefaultAsync(g => g.Id == id, ct);
        if (item is null) return Missing();
        if (!await scope.CanManageBranch(item.BranchId)) return Denied();
        db.BranchGalleryItems.Remove(item);
        await db.SaveChangesAsync(ct);
        return Results.NoContent();
    }

    private static async Task<IResult> UploadBranchReceipt(Guid id, ReceiptUploadInput input, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        if (!await scope.CanManageBranch(id)) return Denied();
        var branch = await db.Branches.IgnoreQueryFilters().Include(b => b.Business).FirstOrDefaultAsync(b => b.Id == id, ct);
        if (branch is null) return Missing();

        var rawData = input.EffectiveData;
        byte[]? bytes = null;
        if (!string.IsNullOrWhiteSpace(rawData))
        {
            try { bytes = Convert.FromBase64String(rawData); }
            catch { return Invalid("فرمت تصویر فیش نامعتبر است."); }

            if (bytes.Length > 5 * 1024 * 1024) return Invalid("حجم تصویر فیش نمی‌تواند بیش از ۵ مگابایت باشد.");
        }
        else if (!scope.IsPlatform)
        {
            return Invalid("تصویر فیش الزامی است.");
        }

        var pricing = await db.GetPlatformPricingAsync();
        var durationMonths = input.PlanDurationMonths switch
        {
            3 => 3,
            6 => 6,
            12 => 12,
            _ => 1
        };

        var discount = durationMonths switch
        {
            3 => pricing.DiscountPercent3Months,
            6 => pricing.DiscountPercent6Months,
            12 => pricing.DiscountPercent12Months,
            _ => 0
        };

        var planType = durationMonths switch
        {
            3 => "Quarterly",
            6 => "SemiAnnual",
            12 => "Annual",
            _ => "Monthly"
        };

        var baseMonthly = pricing.ExtraBranchPrice > 0 ? pricing.ExtraBranchPrice : 300_000m;
        var totalFee = (baseMonthly * durationMonths) * (100 - discount) / 100m;

        branch.Fee = totalFee;
        branch.PlanType = input.PlanType ?? planType;
        if (bytes is not null)
        {
            branch.ReceiptImageData = bytes;
            branch.ReceiptImageContentType = string.IsNullOrWhiteSpace(input.ContentType) ? "image/jpeg" : input.ContentType.Trim();
            branch.ReceiptUploadedAt = DateTimeOffset.UtcNow;
        }
        if (!string.IsNullOrWhiteSpace(input.TrackingCode))
        {
            branch.ReceiptTrackingCode = input.TrackingCode.Trim();
        }
        branch.UpdatedAt = DateTimeOffset.UtcNow;

        if (scope.IsPlatform)
        {
            var now = DateTimeOffset.UtcNow;
            var baseDate = branch.PlanExpiresAt.HasValue && branch.PlanExpiresAt.Value > now
                ? branch.PlanExpiresAt.Value
                : now;
            branch.PlanStartedAt ??= now;
            branch.PlanExpiresAt = baseDate.AddMonths(durationMonths);
            if (branch.Business?.PlanExpiresAt.HasValue == true && branch.PlanExpiresAt.Value > branch.Business.PlanExpiresAt.Value)
            {
                branch.PlanExpiresAt = branch.Business.PlanExpiresAt.Value;
            }
            branch.IsApproved = true;
            branch.IsActive = true;
        }

        await db.SaveChangesAsync(ct);
        return Results.Ok(BranchDto(branch));
    }

    private static async Task<IResult> RenewBusinessPlan(Guid id, BusinessRenewInput input, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        if (!await scope.CanOwnBusiness(id)) return Denied();
        var business = await db.Businesses.IgnoreQueryFilters().Include(b => b.Branches).FirstOrDefaultAsync(b => b.Id == id, ct);
        if (business is null) return Missing();

        var rawData = input.EffectiveData;
        byte[]? bytes = null;
        if (!string.IsNullOrWhiteSpace(rawData))
        {
            try { bytes = Convert.FromBase64String(rawData); }
            catch { return Invalid("فرمت تصویر فیش نامعتبر است."); }

            if (bytes.Length > 5 * 1024 * 1024) return Invalid("حجم تصویر فیش نمی‌تواند بیش از ۵ مگابایت باشد.");
        }
        else if (!scope.IsPlatform)
        {
            return Invalid("تصویر فیش الزامی است.");
        }

        var pricing = await db.GetPlatformPricingAsync();
        var durationMonths = input.PlanDurationMonths switch
        {
            3 => 3,
            6 => 6,
            12 => 12,
            _ => 1
        };

        var discount = durationMonths switch
        {
            3 => pricing.DiscountPercent3Months,
            6 => pricing.DiscountPercent6Months,
            12 => pricing.DiscountPercent12Months,
            _ => 0
        };

        var planType = input.PlanType switch
        {
            "Quarterly" or "3Months" => "Quarterly",
            "SemiAnnual" or "6Months" => "SemiAnnual",
            "Annual" or "12Months" => "Annual",
            _ => "Monthly"
        };

        var activeBranchesCount = business.Branches.Count(b => b.DeletedAt == null && b.IsApproved);
        if (activeBranchesCount < 1) activeBranchesCount = 1;
        var extraBranches = Math.Max(0, activeBranchesCount - 1);

        var baseMonthly = pricing.BaseBusinessPrice + (extraBranches * pricing.ExtraBranchPrice);
        var totalFee = (baseMonthly * durationMonths) * (100 - discount) / 100m;

        var firstBranch = business.Branches.FirstOrDefault(b => b.DeletedAt == null);
        var now = DateTimeOffset.UtcNow;

        var req = new BusinessRequest
        {
            UserId = scope.UserId,
            ApprovedBusinessId = business.Id,
            BusinessName = business.Name,
            Category = business.Category,
            City = business.City,
            Description = $"درخواست تمدید/ارتقای پلن به {planType} از طریق اپلیکیشن",
            ContactPhone = "",
            FirstBranchName = firstBranch?.Name ?? "شعبه اصلی",
            FirstBranchAddress = firstBranch?.Address ?? "",
            PlanType = planType,
            PlanDurationMonths = durationMonths,
            DiscountPercent = discount,
            BasePrice = pricing.BaseBusinessPrice,
            ExtraBranchPrice = pricing.ExtraBranchPrice,
            TotalBranchesCount = activeBranchesCount,
            TotalFee = totalFee,
            ReceiptImageData = bytes,
            ReceiptImageContentType = bytes is not null ? (string.IsNullOrWhiteSpace(input.ContentType) ? "image/jpeg" : input.ContentType.Trim()) : null,
            ReceiptTrackingCode = input.TrackingCode?.Trim(),
            ReceiptUploadedAt = bytes is not null ? now : null,
            Status = scope.IsPlatform ? BusinessRequestStatus.Approved : BusinessRequestStatus.Pending,
            CreatedAt = now,
            UpdatedAt = now,
        };

        if (scope.IsPlatform)
        {
            var baseDate = business.PlanExpiresAt.HasValue && business.PlanExpiresAt.Value > now
                ? business.PlanExpiresAt.Value
                : now;
            business.PlanType = planType;
            business.PlanStartedAt ??= now;
            business.PlanExpiresAt = baseDate.AddMonths(durationMonths);
            business.UpdatedAt = now;
            foreach (var br in business.Branches)
            {
                br.PlanType = planType;
                br.PlanStartedAt ??= business.PlanStartedAt;
                br.PlanExpiresAt = business.PlanExpiresAt;
                if (!br.DeletedAt.HasValue) br.IsActive = true;
                br.UpdatedAt = now;
            }
        }

        db.BusinessRequests.Add(req);
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { success = true, requestId = req.Id });
    }

    private static async Task<IResult> UploadResourceAvatar(Guid id, ImageUploadInput input, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        var resource = await db.Resources.FirstOrDefaultAsync(r => r.Id == id, ct);
        if (resource is null) return Missing();
        if (!await scope.CanManageBranch(resource.BranchId)) return Denied();
        if (string.IsNullOrWhiteSpace(input.Data)) { resource.AvatarData = null; resource.AvatarContentType = null; }
        else { try { resource.AvatarData = Convert.FromBase64String(input.Data); resource.AvatarContentType = input.ContentType ?? "image/jpeg"; } catch { return Invalid("Invalid image data."); } }
        resource.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { avatarUrl = resource.AvatarData != null ? $"/media/resource/{id}/avatar" : null });
    }

    private static async Task<IResult> ListResourceGallery(Guid id, AppDbContext db, CancellationToken ct)
    {
        var items = await db.ResourceGalleryItems.AsNoTracking().Where(g => g.ResourceId == id).OrderBy(g => g.SortOrder).Select(g => new GalleryItemDto(g.Id, g.Caption, g.SortOrder, $"/media/resource/gallery/{g.Id}")).ToListAsync(ct);
        return Results.Ok(items);
    }

    private static async Task<IResult> AddResourceGalleryItem(Guid id, AddGalleryItemInput input, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        var resource = await db.Resources.FirstOrDefaultAsync(r => r.Id == id, ct);
        if (resource is null) return Missing();
        if (!await scope.CanManageBranch(resource.BranchId)) return Denied();
        if (string.IsNullOrWhiteSpace(input.ImageBase64)) return Invalid("Image data is required.");
        byte[] bytes;
        try { bytes = Convert.FromBase64String(input.ImageBase64); } catch { return Invalid("Invalid image data."); }
        var item = new ResourceGalleryItem { ResourceId = id, Caption = input.Caption?.Trim(), SortOrder = input.SortOrder, ContentType = input.ContentType ?? "image/jpeg", ImageData = bytes };
        db.ResourceGalleryItems.Add(item);
        await db.SaveChangesAsync(ct);
        return Results.Ok(new GalleryItemDto(item.Id, item.Caption, item.SortOrder, $"/media/resource/gallery/{item.Id}"));
    }

    private static async Task<IResult> DeleteResourceGalleryItem(Guid id, ApiScope scope, AppDbContext db, CancellationToken ct)
    {
        var item = await db.ResourceGalleryItems.Include(g => g.Resource).FirstOrDefaultAsync(g => g.Id == id, ct);
        if (item is null) return Missing();
        if (!await scope.CanManageBranch(item.Resource.BranchId)) return Denied();
        db.ResourceGalleryItems.Remove(item);
        await db.SaveChangesAsync(ct);
        return Results.NoContent();
    }

    private static async Task<IResult> ListSystemMessages(AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var raw = await db.AdminBroadcastMessages
            .AsNoTracking()
            .Where(m => m.TargetUserId == null || m.TargetUserId == scope.UserId)
            .OrderByDescending(m => m.CreatedAt)
            .ToListAsync(ct);

        var readIds = (await db.AdminMessageReads
            .AsNoTracking()
            .Where(r => r.UserId == scope.UserId)
            .Select(r => r.MessageId)
            .ToListAsync(ct)).ToHashSet();

        var result = raw.Select(m => new
        {
            id = m.Id,
            title = m.Title,
            content = m.Content,
            priority = m.Priority,
            createdAt = m.CreatedAt,
            isRead = readIds.Contains(m.Id)
        });

        return Results.Ok(result);
    }

    private static async Task<IResult> MarkSystemMessageRead(Guid id, AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var exists = await db.AdminBroadcastMessages.AnyAsync(m => m.Id == id && (m.TargetUserId == null || m.TargetUserId == scope.UserId), ct);
        if (!exists) return Missing();

        var already = await db.AdminMessageReads.AnyAsync(r => r.UserId == scope.UserId && r.MessageId == id, ct);
        if (!already)
        {
            db.AdminMessageReads.Add(new AdminMessageRead
            {
                UserId = scope.UserId,
                MessageId = id,
                ReadAt = DateTimeOffset.UtcNow
            });
            await db.SaveChangesAsync(ct);
        }
        return Results.Ok(new { success = true });
    }

    private static async Task<IResult> MarkAllSystemMessagesRead(AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var unreadIds = await db.AdminBroadcastMessages
            .Where(m => m.TargetUserId == null || m.TargetUserId == scope.UserId)
            .Where(m => !db.AdminMessageReads.Any(r => r.UserId == scope.UserId && r.MessageId == m.Id))
            .Select(m => m.Id)
            .ToListAsync(ct);

        foreach (var id in unreadIds)
        {
            db.AdminMessageReads.Add(new AdminMessageRead
            {
                UserId = scope.UserId,
                MessageId = id,
                ReadAt = DateTimeOffset.UtcNow
            });
        }
        if (unreadIds.Count > 0)
        {
            await db.SaveChangesAsync(ct);
        }
        return Results.Ok(new { success = true, count = unreadIds.Count });
    }

    private static async Task<IResult> GetSidebarBadges(AppDbContext db, ApiScope scope, CancellationToken ct)
    {
        var pendingAppointments = await scope.Appointments().CountAsync(a => a.Status == AppointmentStatus.Pending, ct);
        var pendingReviews = await scope.Reviews().CountAsync(r => r.DeletedAt == null && r.Status == ReviewStatus.Pending, ct);

        int pendingRequests = 0;
        int pendingBranchRequests = 0;
        int pendingMyBranches = 0;
        int unreadContactMessages = 0;
        int pendingPasswordResets = 0;

        int? businessPlanDaysLeft = null;
        if (scope.IsPlatform)
        {
            pendingRequests = await db.BusinessRequests.CountAsync(r => r.Status == BusinessRequestStatus.Pending, ct);
            pendingBranchRequests = await db.Branches.CountAsync(b => !b.IsApproved && b.DeletedAt == null, ct);
            unreadContactMessages = await db.ContactMessages.CountAsync(m => !m.IsRead, ct);
            pendingPasswordResets = await db.PasswordResetRequests.CountAsync(r => r.Status == PasswordResetRequestStatus.Pending, ct);
        }
        else
        {
            var myBranchIds = await scope.Branches(managed: true).Select(b => b.Id).ToListAsync(ct);
            pendingMyBranches = await db.Branches.IgnoreQueryFilters().CountAsync(b => myBranchIds.Contains(b.Id) && !b.IsApproved && b.DeletedAt == null, ct);

            var myBusinessPlanExpiresAt = await db.BranchMemberships
                .AsNoTracking()
                .Where(m => m.UserId == scope.UserId && m.DeletedAt == null &&
                            m.Branch.DeletedAt == null && m.Branch.Business.DeletedAt == null &&
                            (m.Role == AppRoles.Owner || m.Role == AppRoles.Manager))
                .Select(m => m.Branch.Business.PlanExpiresAt)
                .FirstOrDefaultAsync(ct);

            if (myBusinessPlanExpiresAt.HasValue)
            {
                var days = (int)Math.Ceiling((myBusinessPlanExpiresAt.Value - DateTimeOffset.UtcNow).TotalDays);
                if (days <= 7)
                {
                    businessPlanDaysLeft = days;
                }
            }
        }

        var eligibleMessages = await db.AdminBroadcastMessages
            .AsNoTracking()
            .Where(m => m.TargetUserId == null || m.TargetUserId == scope.UserId)
            .Select(m => new { m.Id, m.Priority })
            .ToListAsync(ct);

        var readIds = (await db.AdminMessageReads
            .AsNoTracking()
            .Where(r => r.UserId == scope.UserId)
            .Select(r => r.MessageId)
            .ToListAsync(ct)).ToHashSet();

        var unreadList = eligibleMessages.Where(m => !readIds.Contains(m.Id)).ToList();
        var unreadBroadcasts = unreadList.Count;

        string? highestPriority = null;
        if (unreadList.Any(m => string.Equals(m.Priority, "Urgent", StringComparison.OrdinalIgnoreCase)))
            highestPriority = "Urgent";
        else if (unreadList.Any(m => string.Equals(m.Priority, "Important", StringComparison.OrdinalIgnoreCase)))
            highestPriority = "Important";
        else if (unreadBroadcasts > 0)
            highestPriority = "Normal";

        return Results.Ok(new
        {
            pendingAppointments,
            pendingReviews,
            pendingRequests,
            pendingBranchRequests,
            pendingMyBranches,
            unreadContactMessages,
            pendingPasswordResets,
            unreadBroadcasts,
            highestBroadcastPriority = highestPriority,
            businessPlanDaysLeft
        });
    }

    private static async Task<IResult> ListContactMessages(
        AppDbContext db,
        CancellationToken ct,
        string? status = null,
        string? q = null)
    {
        var query = db.ContactMessages.AsNoTracking();

        if (!string.IsNullOrWhiteSpace(status))
        {
            if (status.Equals("unread", StringComparison.OrdinalIgnoreCase))
                query = query.Where(m => !m.IsRead);
            else if (status.Equals("read", StringComparison.OrdinalIgnoreCase))
                query = query.Where(m => m.IsRead);
        }

        if (!string.IsNullOrWhiteSpace(q))
        {
            var term = q.Trim().ToLower();
            query = query.Where(m => m.Name.ToLower().Contains(term) ||
                                     m.ContactInfo.ToLower().Contains(term) ||
                                     m.Subject.ToLower().Contains(term) ||
                                     m.Message.ToLower().Contains(term));
        }

        var list = await query
            .OrderByDescending(m => m.CreatedAt)
            .Select(m => new
            {
                id = m.Id,
                name = m.Name,
                contactInfo = m.ContactInfo,
                subject = m.Subject,
                message = m.Message,
                isRead = m.IsRead,
                adminReply = m.AdminReply,
                repliedAt = m.RepliedAt,
                createdAt = m.CreatedAt
            })
            .ToListAsync(ct);

        return Results.Ok(list);
    }

    private static async Task<IResult> MarkContactMessageRead(
        Guid id,
        AppDbContext db,
        ContactMessageReadInput? input,
        CancellationToken ct)
    {
        var msg = await db.ContactMessages.FindAsync([id], ct);
        if (msg == null) return Missing();

        msg.IsRead = input?.IsRead ?? true;
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { success = true, isRead = msg.IsRead });
    }

    private static async Task<IResult> MarkAllContactMessagesRead(AppDbContext db, CancellationToken ct)
    {
        var unread = await db.ContactMessages.Where(m => !m.IsRead).ToListAsync(ct);
        foreach (var m in unread)
        {
            m.IsRead = true;
        }
        if (unread.Count > 0)
        {
            await db.SaveChangesAsync(ct);
        }
        return Results.Ok(new { success = true, count = unread.Count });
    }

    private static async Task<IResult> ReplyContactMessage(
        Guid id,
        AppDbContext db,
        ContactMessageReplyInput input,
        CancellationToken ct)
    {
        var msg = await db.ContactMessages.FindAsync([id], ct);
        if (msg == null) return Missing();

        if (string.IsNullOrWhiteSpace(input.Reply))
            return Invalid("متن پاسخ نمی‌تواند خالی باشد.");

        msg.AdminReply = input.Reply.Trim();
        msg.RepliedAt = DateTimeOffset.UtcNow;
        msg.IsRead = true;
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { success = true, repliedAt = msg.RepliedAt });
    }

    private static async Task<IResult> DeleteContactMessage(Guid id, AppDbContext db, CancellationToken ct)
    {
        var msg = await db.ContactMessages.FindAsync([id], ct);
        if (msg == null) return Missing();

        db.ContactMessages.Remove(msg);
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { success = true });
    }

    private static async Task<IResult> ListAnnouncementTargets(AppDbContext db, CancellationToken ct)
    {
        var managementRoles = AppRoles.AppointmentManagers;
        var roleUserIds = await db.UserRoles
            .Where(ur => db.Roles.Any(r => r.Id == ur.RoleId && managementRoles.Contains(r.Name)))
            .Select(ur => ur.UserId)
            .Distinct()
            .ToListAsync(ct);

        var memberships = await db.BranchMemberships
            .AsNoTracking()
            .Where(m => m.DeletedAt == null && m.Branch.DeletedAt == null && m.Branch.Business.DeletedAt == null)
            .Select(m => new { m.UserId, m.BranchId, m.Branch.BusinessId })
            .ToListAsync(ct);

        var allowedUserIds = roleUserIds
            .Concat(memberships.Select(m => m.UserId))
            .ToHashSet();

        var users = await db.Users
            .AsNoTracking()
            .Where(u => allowedUserIds.Contains(u.Id))
            .OrderBy(u => u.DisplayName)
            .Select(u => new
            {
                id = u.Id,
                displayName = u.DisplayName,
                phoneNumber = u.PhoneNumber,
                email = u.Email,
                roles = db.UserRoles
                    .Where(ur => ur.UserId == u.Id)
                    .Join(db.Roles, ur => ur.RoleId, r => r.Id, (_, r) => r.Name!)
                    .ToList()
            })
            .ToListAsync(ct);

        var businesses = await db.Businesses
            .AsNoTracking()
            .Where(b => b.DeletedAt == null)
            .OrderBy(b => b.Name)
            .Select(b => new
            {
                id = b.Id,
                name = b.Name,
                city = b.City,
                memberCount = memberships.Where(m => m.BusinessId == b.Id).Select(m => m.UserId).Distinct().Count()
            })
            .ToListAsync(ct);

        var branches = await db.Branches
            .AsNoTracking()
            .Where(b => b.DeletedAt == null && b.Business.DeletedAt == null)
            .OrderBy(b => b.Business.Name)
            .ThenBy(b => b.Name)
            .Select(b => new
            {
                id = b.Id,
                businessId = b.BusinessId,
                name = b.Name,
                businessName = b.Business.Name,
                memberCount = memberships.Where(m => m.BranchId == b.Id).Select(m => m.UserId).Distinct().Count()
            })
            .ToListAsync(ct);

        return Results.Ok(new { users, businesses, branches });
    }

    private static async Task<IResult> ListAnnouncements(AppDbContext db, CancellationToken ct)
    {
        var list = await db.AdminBroadcastMessages
            .Include(m => m.TargetUser)
            .AsNoTracking()
            .OrderByDescending(m => m.CreatedAt)
            .Select(m => new
            {
                id = m.Id,
                title = m.Title,
                content = m.Content,
                priority = m.Priority,
                targetUserId = m.TargetUserId,
                targetUserName = m.TargetUser != null ? m.TargetUser.DisplayName : null,
                targetUserPhone = m.TargetUser != null ? (m.TargetUser.PhoneNumber ?? m.TargetUser.Email) : null,
                createdAt = m.CreatedAt
            })
            .ToListAsync(ct);

        return Results.Ok(list);
    }

    private static async Task<IResult> CreateAnnouncement(
        AppDbContext db,
        ApiScope scope,
        AnnouncementCreateInput input,
        CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(input.Title)) return Invalid("عنوان پیام الزامی است.");
        if (string.IsNullOrWhiteSpace(input.Content)) return Invalid("متن پیام الزامی است.");

        var title = input.Title.Trim();
        var content = input.Content.Trim();
        var priority = string.IsNullOrWhiteSpace(input.Priority) ? "Normal" : input.Priority.Trim();
        var now = DateTimeOffset.UtcNow;

        var hasTargetedSelection = input.TargetBusinessId.HasValue
            || input.TargetBranchId.HasValue
            || input.TargetUserId.HasValue
            || (input.TargetUserIds is { Count: > 0 });

        if (!hasTargetedSelection)
        {
            var item = new AdminBroadcastMessage
            {
                SenderId = scope.UserId,
                TargetUserId = null,
                Title = title,
                Content = content,
                Priority = priority,
                CreatedAt = now,
                UpdatedAt = now
            };

            db.AdminBroadcastMessages.Add(item);
            await db.SaveChangesAsync(ct);

            return Results.Ok(new
            {
                id = item.Id,
                title = item.Title,
                content = item.Content,
                priority = item.Priority,
                createdAt = item.CreatedAt,
                sentCount = 1
            });
        }

        var managementRoles = AppRoles.AppointmentManagers;
        var roleUserIds = await db.UserRoles
            .Where(ur => db.Roles.Any(r => r.Id == ur.RoleId && managementRoles.Contains(r.Name)))
            .Select(ur => ur.UserId)
            .Distinct()
            .ToListAsync(ct);

        var memberUserIds = await db.BranchMemberships
            .AsNoTracking()
            .Where(m => m.DeletedAt == null && m.Branch.DeletedAt == null && m.Branch.Business.DeletedAt == null)
            .Select(m => m.UserId)
            .Distinct()
            .ToListAsync(ct);

        var allowedUserIds = roleUserIds.Concat(memberUserIds).ToHashSet();

        var resolvedTargetIds = new HashSet<Guid>();
        if (input.TargetBusinessId is Guid bizId && bizId != Guid.Empty)
        {
            var bizUsers = await db.BranchMemberships
                .AsNoTracking()
                .Where(m => m.DeletedAt == null && m.Branch.DeletedAt == null && m.Branch.BusinessId == bizId)
                .Select(m => m.UserId)
                .Distinct()
                .ToListAsync(ct);
            foreach (var uid in bizUsers) resolvedTargetIds.Add(uid);
        }

        if (input.TargetBranchId is Guid branchId && branchId != Guid.Empty)
        {
            var branchUsers = await db.BranchMemberships
                .AsNoTracking()
                .Where(m => m.DeletedAt == null && m.BranchId == branchId)
                .Select(m => m.UserId)
                .Distinct()
                .ToListAsync(ct);
            foreach (var uid in branchUsers) resolvedTargetIds.Add(uid);
        }

        if (input.TargetUserId is Guid singleId && singleId != Guid.Empty && allowedUserIds.Contains(singleId))
        {
            resolvedTargetIds.Add(singleId);
        }

        if (input.TargetUserIds is { Count: > 0 })
        {
            foreach (var uid in input.TargetUserIds)
            {
                if (uid != Guid.Empty && allowedUserIds.Contains(uid))
                {
                    resolvedTargetIds.Add(uid);
                }
            }
        }

        if (resolvedTargetIds.Count == 0)
        {
            return Invalid("هیچ کاربر دارای دسترسی به پنل مدیریت برای ارسال پیام یافت نشد.");
        }

        var items = resolvedTargetIds.Select(uid => new AdminBroadcastMessage
        {
            SenderId = scope.UserId,
            TargetUserId = uid,
            Title = title,
            Content = content,
            Priority = priority,
            CreatedAt = now,
            UpdatedAt = now
        }).ToList();

        db.AdminBroadcastMessages.AddRange(items);
        await db.SaveChangesAsync(ct);

        var first = items[0];
        return Results.Ok(new
        {
            id = first.Id,
            title = first.Title,
            content = first.Content,
            priority = first.Priority,
            createdAt = first.CreatedAt,
            sentCount = items.Count
        });
    }

    private static async Task<IResult> DeleteAnnouncement(Guid id, AppDbContext db, CancellationToken ct)
    {
        var item = await db.AdminBroadcastMessages.FindAsync([id], ct);
        if (item == null) return Missing();

        db.AdminBroadcastMessages.Remove(item);
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { success = true });
    }

    private static async Task<IResult> ListReleases(AppDbContext db, CancellationToken ct)
    {
        var items = await db.AppReleases.AsNoTracking()
            .OrderByDescending(r => r.VersionCode)
            .Select(r => new AppReleaseDto(
                r.Id,
                r.VersionName,
                r.VersionCode,
                r.ReleaseNotes,
                r.IsForceUpdate,
                r.IsActive,
                r.ApkFileName,
                r.ApkFileSize,
                r.ExternalDownloadUrl,
                r.BazaarPackageName,
                r.CreatedAt,
                r.ApkData != null && r.ApkData.Length > 0
            ))
            .ToListAsync(ct);

        return Results.Ok(new { items });
    }

    private static async Task<IResult> CreateRelease(AppReleaseCreateInput input, AppDbContext db, CancellationToken ct)
    {
        if (string.IsNullOrWhiteSpace(input.VersionName))
            return ApiResults.Error("invalid_version", "نام نسخه را وارد کنید.");
        if (input.VersionCode <= 0)
            return ApiResults.Error("invalid_code", "شماره نسخه باید یک عدد مثبت باشد.");

        byte[]? apkBytes = null;
        if (!string.IsNullOrWhiteSpace(input.ApkBase64))
        {
            try
            {
                var cleanBase64 = input.ApkBase64;
                var commaIdx = cleanBase64.IndexOf(',');
                if (commaIdx >= 0) cleanBase64 = cleanBase64[(commaIdx + 1)..];
                apkBytes = Convert.FromBase64String(cleanBase64);
            }
            catch
            {
                return ApiResults.Error("invalid_apk", "فرمت فایل APK بارگذاری‌شده نامعتبر است.");
            }
        }

        var release = new AppRelease
        {
            VersionName = input.VersionName.Trim(),
            VersionCode = input.VersionCode,
            ReleaseNotes = input.ReleaseNotes?.Trim() ?? string.Empty,
            IsForceUpdate = input.IsForceUpdate,
            IsActive = input.IsActive,
            ExternalDownloadUrl = string.IsNullOrWhiteSpace(input.ExternalDownloadUrl) ? null : input.ExternalDownloadUrl.Trim(),
            BazaarPackageName = string.IsNullOrWhiteSpace(input.BazaarPackageName) ? "com.leon.be_nobat" : input.BazaarPackageName.Trim(),
            ApkFileName = string.IsNullOrWhiteSpace(input.ApkFileName) ? $"benobat-v{input.VersionName.Trim()}.apk" : input.ApkFileName.Trim(),
            ApkFileSize = apkBytes?.LongLength,
            ApkContentType = "application/vnd.android.package-archive",
            ApkData = apkBytes,
            CreatedAt = DateTimeOffset.UtcNow,
            UpdatedAt = DateTimeOffset.UtcNow
        };

        db.AppReleases.Add(release);
        await db.SaveChangesAsync(ct);

        return Results.Ok(new AppReleaseDto(
            release.Id,
            release.VersionName,
            release.VersionCode,
            release.ReleaseNotes,
            release.IsForceUpdate,
            release.IsActive,
            release.ApkFileName,
            release.ApkFileSize,
            release.ExternalDownloadUrl,
            release.BazaarPackageName,
            release.CreatedAt,
            release.ApkData != null && release.ApkData.Length > 0
        ));
    }

    private static async Task<IResult> UpdateRelease(Guid id, AppReleaseUpdateInput input, AppDbContext db, CancellationToken ct)
    {
        var release = await db.AppReleases.FindAsync([id], ct);
        if (release == null) return Missing();

        if (string.IsNullOrWhiteSpace(input.VersionName))
            return ApiResults.Error("invalid_version", "نام نسخه را وارد کنید.");
        if (input.VersionCode <= 0)
            return ApiResults.Error("invalid_code", "شماره نسخه باید یک عدد مثبت باشد.");

        release.VersionName = input.VersionName.Trim();
        release.VersionCode = input.VersionCode;
        release.ReleaseNotes = input.ReleaseNotes?.Trim() ?? string.Empty;
        release.IsForceUpdate = input.IsForceUpdate;
        release.IsActive = input.IsActive;
        release.ExternalDownloadUrl = string.IsNullOrWhiteSpace(input.ExternalDownloadUrl) ? null : input.ExternalDownloadUrl.Trim();
        release.BazaarPackageName = string.IsNullOrWhiteSpace(input.BazaarPackageName) ? "com.leon.be_nobat" : input.BazaarPackageName.Trim();

        if (!string.IsNullOrWhiteSpace(input.ApkBase64))
        {
            try
            {
                var cleanBase64 = input.ApkBase64;
                var commaIdx = cleanBase64.IndexOf(',');
                if (commaIdx >= 0) cleanBase64 = cleanBase64[(commaIdx + 1)..];
                var bytes = Convert.FromBase64String(cleanBase64);
                release.ApkData = bytes;
                release.ApkFileSize = bytes.LongLength;
                release.ApkContentType = "application/vnd.android.package-archive";
                if (!string.IsNullOrWhiteSpace(input.ApkFileName))
                {
                    release.ApkFileName = input.ApkFileName.Trim();
                }
            }
            catch
            {
                return ApiResults.Error("invalid_apk", "فرمت فایل APK بارگذاری‌شده نامعتبر است.");
            }
        }

        release.UpdatedAt = DateTimeOffset.UtcNow;
        await db.SaveChangesAsync(ct);

        return Results.Ok(new AppReleaseDto(
            release.Id,
            release.VersionName,
            release.VersionCode,
            release.ReleaseNotes,
            release.IsForceUpdate,
            release.IsActive,
            release.ApkFileName,
            release.ApkFileSize,
            release.ExternalDownloadUrl,
            release.BazaarPackageName,
            release.CreatedAt,
            release.ApkData != null && release.ApkData.Length > 0
        ));
    }

    private static async Task<IResult> DeleteRelease(Guid id, AppDbContext db, CancellationToken ct)
    {
        var release = await db.AppReleases.FindAsync([id], ct);
        if (release == null) return Missing();

        db.AppReleases.Remove(release);
        await db.SaveChangesAsync(ct);
        return Results.Ok(new { success = true });
    }
}

public sealed record ManagementActiveInput(bool Active);
public sealed record ManagementBusinessInput(
    string Name, string Slug = "", string Category = "عمومی", string City = "تهران", string Description = "", bool RequiresApproval = true,
    string FirstBranchName = "شعبه مرکزی", Guid? OwnerId = null, string? FirstBranchAddress = null, List<WeeklyTimeRange>? FirstBranchWeeklyHours = null,
    int? CancellationNoticeMinutes = null, int? DepositPercentage = null, string? DepositCardNumber = null, string? DepositIban = null,
    string? DepositAccountHolder = null, string? AvatarBase64 = null, string? HeaderBase64 = null,
    string? Telegram = null, string? Instagram = null, string? WhatsApp = null, string? Eitaa = null, string? Bale = null,
    string? Rubika = null, string? LinkedIn = null, string? Twitter = null, string? Aparat = null, string? Website = null,
    string? PlanType = null, DateTimeOffset? PlanExpiresAt = null, int? MaxAdvanceDays = null);

public sealed record ManagementBusinessDto(
    Guid Id, string Name, string Slug, string Category, string City, string Description, bool RequiresApproval, bool Active,
    Guid? FirstBranchId = null, int CancellationNoticeMinutes = 120, string? AvatarUrl = null, string? HeaderUrl = null,
    int? DepositPercentage = null, string? DepositCardNumber = null, string? DepositIban = null, string? DepositAccountHolder = null,
    string? Telegram = null, string? Instagram = null, string? WhatsApp = null, string? Eitaa = null, string? Bale = null,
    string? Rubika = null, string? LinkedIn = null, string? Twitter = null, string? Aparat = null, string? Website = null,
    string? PlanType = null, DateTimeOffset? PlanStartedAt = null, DateTimeOffset? PlanExpiresAt = null, int? DaysUntilPlanExpiration = null, bool IsPlanExpired = false, int ActiveBranchesCount = 0,
    int MaxAdvanceDays = 90);

public sealed record ManagementBranchInput(
    Guid BusinessId, string Name, string Address = "", string TimeZoneId = "Asia/Tehran", int OpenHour = 8, int CloseHour = 20,
    List<WeeklyTimeRange>? WeeklyHours = null, int? CancellationNoticeMinutes = null, int? DepositPercentage = null,
    string? DepositCardNumber = null, string? DepositIban = null, string? DepositAccountHolder = null,
    string? AvatarBase64 = null, string? HeaderBase64 = null, double? Latitude = null, double? Longitude = null,
    string? Telegram = null, string? Instagram = null, string? WhatsApp = null, string? Eitaa = null, string? Bale = null,
    string? Rubika = null, string? LinkedIn = null, string? Twitter = null, string? Aparat = null, string? Website = null,
    string? Phone = null, int? MaxAdvanceDays = null);

public sealed record ManagementBranchDto(
    Guid Id, Guid BusinessId, string Name, string Address, string TimeZoneId, int OpenHour, int CloseHour, bool Active,
    List<WeeklyTimeRange>? WeeklyHours = null, string? BusinessName = null, bool IsApproved = true, int? CancellationNoticeMinutes = null,
    string? AvatarUrl = null, string? HeaderUrl = null, int? DepositPercentage = null, string? DepositCardNumber = null,
    string? DepositIban = null, string? DepositAccountHolder = null, double? Latitude = null, double? Longitude = null,
    string? InviteCode = null, decimal? Fee = null, bool HasReceipt = false, string? ReceiptTrackingCode = null,
    string? ReceiptUploadedAt = null, string? ReceiptImageUrl = null, string? PlanType = null, DateTimeOffset? PlanExpiresAt = null,
    bool IsPlanExpired = false,
    string? Telegram = null, string? Instagram = null, string? WhatsApp = null, string? Eitaa = null, string? Bale = null,
    string? Rubika = null, string? LinkedIn = null, string? Twitter = null, string? Aparat = null, string? Website = null,
    string? Phone = null, int? MaxAdvanceDays = null);
public sealed record ManagementResourceInput(Guid BranchId, string Name, string Kind = "staff", Guid? UserId = null, string? AvatarBase64 = null);
public sealed record ManagementResourceDto(Guid Id, Guid BranchId, string Name, string Kind, Guid? UserId, bool Active, string? AvatarUrl = null);
public sealed record ImageUploadInput(string? Data, string? ContentType);
public sealed record AddGalleryItemInput(string ImageBase64, string? ContentType = "image/jpeg", string? Caption = null, int SortOrder = 0);
public sealed record ManagementMembershipInput(Guid BranchId, Guid UserId, string Role = AppRoles.Staff);
public sealed record ManagementMembershipDto(Guid Id, Guid BranchId, Guid UserId, string Role, string DisplayName, string? Email);
public sealed record ManagementPersonDto(Guid Id, string DisplayName, string? Email, string? PhoneNumber, bool Active, int Visits = 0, double? Rating = null, string? Role = null, string? BranchName = null, string? BusinessName = null, Guid? BranchId = null, Guid? BusinessId = null, Guid? MembershipId = null);
public sealed record ManagementTeamRoleInput(Guid BranchId, string Role);
public sealed record ManagementTeamMemberInput(string Name, string? Email, string? Phone, Guid BranchId, string Role = AppRoles.Staff);
public sealed record ManagementCustomerInput(string Name, string? Email, string? Phone);
public sealed record ManagementServiceInput(Guid BusinessId, string Name, string Description = "", int DurationMinutes = 30, decimal Price = 0, string Currency = "IRR", Guid? CatalogItemId = null, Guid? BranchId = null, Guid[]? ResourceIds = null, int? CancellationNoticeMinutes = null, int SortOrder = 0);
public sealed record ManagementServiceDto(Guid Id, Guid BusinessId, Guid? CatalogItemId, string Name, string Description, int DurationMinutes, decimal Price, string Currency, Guid[] BranchIds, Guid[] ResourceIds, bool Active, int? CancellationNoticeMinutes = null, int SortOrder = 0);
public sealed record ManagementBranchServiceInput(decimal? Price = null, int? CancellationNoticeMinutes = null);
public sealed record ManagementBranchServiceDto(Guid Id, Guid BranchId, Guid ServiceId, decimal? Price, decimal EffectivePrice, string ServiceName, int? CancellationNoticeMinutes = null);
public sealed record ManagementResourceServicesInput(Guid[] ServiceIds);
public sealed record ManagementAccountDto(Guid Id, string DisplayName, string? Email);
public sealed record ManagementContextMembership(Guid BranchId, Guid BusinessId, string BranchName, string Role, bool CanManageBusiness, bool CanManageAppointments);
public sealed record ManagementAvailabilityInput(Guid BusinessId, DateOnly EffectiveDate, TimeOnly StartsAt, TimeOnly EndsAt, Guid? BranchId = null, Guid? ResourceId = null, bool IsAvailable = true);
public sealed record ManagementAvailabilityDto(Guid Id, Guid BusinessId, Guid? BranchId, Guid? ResourceId, DateOnly? EffectiveDate, string DayOfWeek, TimeOnly StartsAt, TimeOnly EndsAt, bool IsAvailable, string? BusinessName = null, string? BranchName = null, string? ResourceName = null);
public sealed record ManagementStatusInput(string Status, DateTimeOffset? NewStartsAt = null);
public sealed record ManagementAppointmentDto(Guid Id, Guid BranchId, Guid BusinessId, Guid ServiceId, Guid? ResourceId, Guid CustomerId, DateTimeOffset StartsAt, DateTimeOffset EndsAt, string Status, decimal FinalPrice, string Currency, string CustomerNote, string BranchName, string ServiceName, string? ResourceName, string CustomerName, string? CustomerEmail, string? CustomerPhoneNumber, string BusinessName, string TimeZoneId, string[] ServiceNames, string TrackingCode, bool DepositRequired = false, int DepositPercentage = 0, decimal DepositAmount = 0, string? DepositTrackingCode = null, DateTimeOffset? DepositPaidAt = null, bool HasDepositReceipt = false, string? CancelledBy = null)
{
    public string[] ServiceNames { get; init; } = ServiceNames.Length == 0 ? [ServiceName] : ServiceNames;
}
public sealed record ManagementReviewDto(Guid Id, Guid BusinessId, Guid? BranchId, Guid CustomerId, Guid? AppointmentId, int Rating, string Comment, string? ManagerReply, string Status, string CustomerName, bool Active, DateTimeOffset CreatedAt, string? BusinessName = null, string? BranchName = null);
public sealed record ManagementModerationInput(string Status, string? ManagerReply = null);
public sealed record ManagementReplyInput(string? ManagerReply);
public sealed record ManagementCustomerReviewInput(Guid AppointmentId, int Rating, string Comment = "");
public sealed record ManagementCustomerReviewDto(Guid Id, Guid AppointmentId, Guid BusinessId, Guid BranchId, Guid CustomerId, Guid AuthorId, int Rating, string Comment, string CustomerName, string AuthorName, DateTimeOffset CreatedAt);
public sealed record ManagementCatalogInput(string Name, string Slug, string Category = "عمومی", string Description = "", int SuggestedDurationMinutes = 30, bool IsPublished = true);
public sealed record ManagementCatalogDto(Guid Id, string Name, string Slug, string Category, string Description, int SuggestedDurationMinutes, bool IsPublished, bool Active, int UsageCount = 0);
public sealed record ManagementCategoryInput(string Name, string Kind = "Business", int SortOrder = 0, bool IsActive = true);
public sealed record ManagementCategoryDto(Guid Id, string Name, string Kind, int SortOrder, bool Active);
public sealed record ManagementUserInput(string DisplayName, string? Email, string PhoneNumber, string Role = AppRoles.Customer);
public sealed record ManagementUserDto(Guid Id, string DisplayName, string? Email, string? PhoneNumber, bool Active, string[] Roles);
public sealed record ManagementCreatedUserDto(Guid Id, string DisplayName, string? Email, string? PhoneNumber, string TemporaryPassword);
public sealed record ManagementRolesInput(string[] Roles);
public sealed record PlatformPricingDto(
    decimal BaseBusinessPrice,
    decimal ExtraBranchPrice,
    string CardNumber,
    string Iban,
    string AccountHolder,
    string PaymentInstructions,
    string BankName = "",
    string AccountNumber = "",
    string Address = "",
    double? Latitude = null,
    double? Longitude = null,
    string Phone = "",
    string SupportPhone = "",
    string Mobile = "",
    string Email = "",
    string InfoEmail = "",
    string WorkingHoursWeekdays = "",
    string WorkingHoursThursdays = "",
    string WorkingHoursHolidays = "",
    string Telegram = "",
    string Instagram = "",
    string Eitaa = "",
    string Twitter = "",
    string Bale = "",
    string Rubika = "",
    string WhatsApp = "",
    string LinkedIn = "",
    string Aparat = "",
    string CafeBazaarUrl = "",
    string MyketUrl = "",
    string DirectApkUrl = "",
    int DiscountPercent3Months = 10,
    int DiscountPercent6Months = 15,
    int DiscountPercent12Months = 20
);
public sealed record PlatformPricingInput(decimal BaseBusinessPrice, decimal ExtraBranchPrice, string CardNumber, string Iban, string AccountHolder, string PaymentInstructions, string BankName = "", string AccountNumber = "");
public sealed record PlatformSettingsDto(
    decimal BaseBusinessPrice,
    decimal ExtraBranchPrice,
    string CardNumber,
    string Iban,
    string AccountHolder,
    string PaymentInstructions,
    string Address,
    double? Latitude,
    double? Longitude,
    string Phone,
    string SupportPhone,
    string Mobile,
    string Email,
    string InfoEmail,
    string BankName,
    string AccountNumber,
    string WorkingHoursWeekdays,
    string WorkingHoursThursdays,
    string WorkingHoursHolidays,
    string Telegram,
    string Instagram,
    string Eitaa,
    string Twitter = "",
    string Bale = "",
    string Rubika = "",
    string WhatsApp = "",
    string LinkedIn = "",
    string Aparat = "",
    string CafeBazaarUrl = "",
    string MyketUrl = "",
    string DirectApkUrl = "",
    int DiscountPercent3Months = 10,
    int DiscountPercent6Months = 15,
    int DiscountPercent12Months = 20
);
public sealed record PlatformSettingsInput(
    decimal BaseBusinessPrice,
    decimal ExtraBranchPrice,
    string CardNumber,
    string Iban,
    string AccountHolder,
    string PaymentInstructions,
    string Address = "",
    double? Latitude = null,
    double? Longitude = null,
    string Phone = "",
    string SupportPhone = "",
    string Mobile = "",
    string Email = "",
    string InfoEmail = "",
    string BankName = "",
    string AccountNumber = "",
    string WorkingHoursWeekdays = "",
    string WorkingHoursThursdays = "",
    string WorkingHoursHolidays = "",
    string Telegram = "",
    string Instagram = "",
    string Eitaa = "",
    string Twitter = "",
    string Bale = "",
    string Rubika = "",
    string WhatsApp = "",
    string LinkedIn = "",
    string Aparat = "",
    string CafeBazaarUrl = "",
    string MyketUrl = "",
    string DirectApkUrl = "",
    int DiscountPercent3Months = 10,
    int DiscountPercent6Months = 15,
    int DiscountPercent12Months = 20
);
public sealed record RequestedBranchDto(string Name, string Address);
public sealed record ReceiptUploadInput(string? TrackingCode, string ContentType, string? DataBase64 = null, string? ImageBase64 = null, string? PlanType = null, int? PlanDurationMonths = null)
{
    public string EffectiveData => !string.IsNullOrWhiteSpace(DataBase64) ? DataBase64 : (ImageBase64 ?? string.Empty);
}
public sealed record BusinessRenewInput(string PlanType, int PlanDurationMonths, string? TrackingCode, string ContentType, string? DataBase64 = null, string? ImageBase64 = null)
{
    public string EffectiveData => !string.IsNullOrWhiteSpace(DataBase64) ? DataBase64 : (ImageBase64 ?? string.Empty);
}
public sealed record BusinessRequestInput(string BusinessName, string Category = "عمومی", string City = "تهران", string Description = "", string ContactPhone = "", string FirstBranchName = "شعبه مرکزی", string FirstBranchAddress = "", RequestedBranchDto[]? AdditionalBranches = null, string PlanType = "Trial7Days", int PlanDurationMonths = 0, int DiscountPercent = 0);
public sealed record BusinessRequestDto(Guid Id, Guid UserId, string UserName, string? UserEmail, string? UserPhone, string BusinessName, string Category, string City, string Description, string ContactPhone, string FirstBranchName, string FirstBranchAddress, RequestedBranchDto[] AdditionalBranches, decimal BasePrice, decimal ExtraBranchPrice, int TotalBranchesCount, decimal TotalFee, bool HasReceipt, string? ReceiptTrackingCode, DateTimeOffset? ReceiptUploadedAt, string Status, string? ReviewNote, Guid? ApprovedBusinessId, DateTimeOffset CreatedAt, string? ReceiptImageUrl = null, string PlanType = "Trial7Days", int PlanDurationMonths = 0, int DiscountPercent = 0);
public sealed record ReviewBusinessRequestInput(string? Note = null);
public sealed record ApproveBusinessRequestInput(string? PlanType = null);
public sealed record PlatformPlanAdjustInput(
    string? PlanType = null,
    string Mode = "set",
    DateTimeOffset? PlanStartedAt = null,
    DateTimeOffset? PlanExpiresAt = null,
    int DeltaMonths = 0,
    int DeltaDays = 0);
public sealed record ContactMessageReadInput(bool IsRead = true);
public sealed record ContactMessageReplyInput(string Reply);
public sealed record AnnouncementCreateInput(
    string Title,
    string Content,
    string Priority = "Normal",
    Guid? TargetUserId = null,
    IReadOnlyList<Guid>? TargetUserIds = null,
    Guid? TargetBranchId = null,
    Guid? TargetBusinessId = null);
public sealed record WalkInAppointmentInput(Guid BranchId, Guid? ServiceId, Guid? ResourceId, DateTimeOffset StartsAt, string? CustomerName, string? PhoneNumber, string? Note, IReadOnlyList<Guid>? ServiceIds = null);
public sealed record MoveAppointmentInput(DateTimeOffset TargetStartsAt, Guid? SwapWithAppointmentId = null, bool AllowOverlap = false);
public sealed record AppReleaseDto(Guid Id, string VersionName, int VersionCode, string ReleaseNotes, bool IsForceUpdate, bool IsActive, string? ApkFileName, long? ApkFileSize, string? ExternalDownloadUrl, string? BazaarPackageName, DateTimeOffset CreatedAt, bool HasApkFile);
public sealed record AppReleaseCreateInput(string VersionName, int VersionCode, string ReleaseNotes = "", bool IsForceUpdate = false, bool IsActive = true, string? ExternalDownloadUrl = null, string? BazaarPackageName = "com.leon.be_nobat", string? ApkFileName = null, string? ApkBase64 = null);
public sealed record AppReleaseUpdateInput(string VersionName, int VersionCode, string ReleaseNotes = "", bool IsForceUpdate = false, bool IsActive = true, string? ExternalDownloadUrl = null, string? BazaarPackageName = "com.leon.be_nobat", string? ApkFileName = null, string? ApkBase64 = null);
public sealed record PasswordResetRequestDto(Guid Id, Guid? UserId, string? UserDisplayName, string? UserEmail, string? UserPhoneNumber, string Identifier, string? ContactInfo, string Status, DateTimeOffset CreatedAt, DateTimeOffset? ResolvedAt, string? AdminNote);
