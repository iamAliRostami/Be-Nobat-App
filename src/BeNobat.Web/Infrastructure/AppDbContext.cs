using BeNobat.Web.Domain;
using BeNobat.Web.Security;
using Microsoft.AspNetCore.DataProtection.EntityFrameworkCore;
using Microsoft.AspNetCore.Identity;
using Microsoft.AspNetCore.Identity.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore;

namespace BeNobat.Web.Infrastructure;

public sealed class AppDbContext(DbContextOptions<AppDbContext> options)
    : IdentityDbContext<AppUser, IdentityRole<Guid>, Guid>(options), IDataProtectionKeyContext
{
    public DbSet<DataProtectionKey> DataProtectionKeys => Set<DataProtectionKey>();
    public DbSet<Business> Businesses => Set<Business>();
    public DbSet<Branch> Branches => Set<Branch>();
    public DbSet<Service> Services => Set<Service>();
    public DbSet<ServiceCatalogItem> ServiceCatalogItems => Set<ServiceCatalogItem>();
    public DbSet<Resource> Resources => Set<Resource>();
    public DbSet<Appointment> Appointments => Set<Appointment>();
    public DbSet<BranchMembership> BranchMemberships => Set<BranchMembership>();
    public DbSet<AvailabilityRule> AvailabilityRules => Set<AvailabilityRule>();
    public DbSet<Review> Reviews => Set<Review>();
    public DbSet<CustomerReview> CustomerReviews => Set<CustomerReview>();
    public DbSet<BranchService> BranchServices => Set<BranchService>();
    public DbSet<ServiceResource> ServiceResources => Set<ServiceResource>();
    public DbSet<AppointmentService> AppointmentServices => Set<AppointmentService>();
    public DbSet<CategoryDefinition> CategoryDefinitions => Set<CategoryDefinition>();
    public DbSet<FavoriteBusiness> FavoriteBusinesses => Set<FavoriteBusiness>();
    public DbSet<BusinessRequest> BusinessRequests => Set<BusinessRequest>();
    public DbSet<PlatformPricingSettings> PlatformPricingSettings => Set<PlatformPricingSettings>();
    public DbSet<BusinessGalleryItem> BusinessGalleryItems => Set<BusinessGalleryItem>();
    public DbSet<BranchGalleryItem> BranchGalleryItems => Set<BranchGalleryItem>();
    public DbSet<ResourceGalleryItem> ResourceGalleryItems => Set<ResourceGalleryItem>();
    public DbSet<ContactMessage> ContactMessages => Set<ContactMessage>();
    public DbSet<AdminBroadcastMessage> AdminBroadcastMessages => Set<AdminBroadcastMessage>();
    public DbSet<AdminMessageRead> AdminMessageReads => Set<AdminMessageRead>();
    public DbSet<PasswordResetRequest> PasswordResetRequests => Set<PasswordResetRequest>();
    public DbSet<AppRelease> AppReleases => Set<AppRelease>();
    public DbSet<WebPushSubscription> WebPushSubscriptions => Set<WebPushSubscription>();
    public DbSet<WebPushVapidKey> WebPushVapidKeys => Set<WebPushVapidKey>();

    protected override void OnModelCreating(ModelBuilder builder)
    {
        base.OnModelCreating(builder);
        builder.HasDefaultSchema("benobat");
        builder.Entity<WebPushSubscription>().HasIndex(x => x.Endpoint).IsUnique();
        builder.Entity<WebPushSubscription>().HasIndex(x => x.UserId);
        builder.Entity<WebPushSubscription>().HasQueryFilter(x => x.DeletedAt == null);
        builder.Entity<Business>().HasIndex(x => x.Slug).IsUnique();
        builder.Entity<Business>().Property(x => x.CancellationNoticeMinutes).HasDefaultValue(120).HasSentinel(-1);
        builder.Entity<Business>().Property(x => x.MaxAdvanceDays).HasDefaultValue(BookingPolicy.MaxAdvanceDays).HasSentinel(-1);
        builder.Entity<Business>().ToTable(t => t.HasCheckConstraint("CK_Business_CancellationNotice", "\"CancellationNoticeMinutes\" BETWEEN 0 AND 129600"));
        builder.Entity<Business>().ToTable(t => t.HasCheckConstraint("CK_Business_MaxAdvanceDays", "\"MaxAdvanceDays\" BETWEEN 1 AND 365"));
        builder.Entity<Branch>().ToTable(t => t.HasCheckConstraint("CK_Branch_CancellationNotice", "\"CancellationNoticeMinutes\" BETWEEN 0 AND 129600"));
        builder.Entity<Branch>().ToTable(t => t.HasCheckConstraint("CK_Branch_MaxAdvanceDays", "\"MaxAdvanceDays\" BETWEEN 1 AND 365"));
        builder.Entity<Service>().ToTable(t => t.HasCheckConstraint("CK_Service_CancellationNotice", "\"CancellationNoticeMinutes\" BETWEEN 0 AND 129600"));
        builder.Entity<BranchService>().ToTable(t => t.HasCheckConstraint("CK_BranchService_CancellationNotice", "\"CancellationNoticeMinutes\" BETWEEN 0 AND 129600"));
        builder.Entity<CategoryDefinition>().Property(x => x.Kind).HasConversion<string>();
        builder.Entity<CategoryDefinition>().HasIndex(x => new { x.Kind, x.Name }).IsUnique();
        builder.Entity<FavoriteBusiness>().HasIndex(x => new { x.UserId, x.BusinessId }).IsUnique();
        builder.Entity<FavoriteBusiness>().HasOne(x => x.User).WithMany().HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<FavoriteBusiness>().HasOne(x => x.Business).WithMany().HasForeignKey(x => x.BusinessId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<Branch>().HasOne(x => x.Business).WithMany(x => x.Branches)
            .HasForeignKey(x => x.BusinessId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<Service>().HasOne(x => x.Business).WithMany(x => x.Services)
            .HasForeignKey(x => x.BusinessId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<Service>().HasOne(x => x.CatalogItem).WithMany(x => x.BusinessServices)
            .HasForeignKey(x => x.CatalogItemId).OnDelete(DeleteBehavior.SetNull);
        builder.Entity<Service>().HasIndex(x => new { x.BusinessId, x.CatalogItemId }).IsUnique()
            .HasFilter("\"CatalogItemId\" IS NOT NULL");
        builder.Entity<ServiceCatalogItem>().HasIndex(x => x.Slug).IsUnique();
        builder.Entity<Resource>().HasOne(x => x.Branch).WithMany(x => x.Resources)
            .HasForeignKey(x => x.BranchId).OnDelete(DeleteBehavior.Restrict);
        // [feature] پیوند اختیاری منبع «عضو تیم» به حساب کاربری.
        builder.Entity<Resource>().HasOne(x => x.User).WithMany()
            .HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.SetNull);
        builder.Entity<Service>().Property(x => x.Price).HasPrecision(18, 2);
        builder.Entity<Service>().ToTable(t =>
        {
            t.HasCheckConstraint("CK_Services_Duration", "\"DurationMinutes\" > 0");
            t.HasCheckConstraint("CK_Services_Price", "\"Price\" >= 0");
        });
        builder.Entity<BranchService>().Property(x => x.Price).HasPrecision(18, 2);
        builder.Entity<BranchService>().HasIndex(x => new { x.BranchId, x.ServiceId }).IsUnique();
        builder.Entity<BranchService>().HasOne(x => x.Branch).WithMany(x => x.BranchServices).HasForeignKey(x => x.BranchId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<BranchService>().HasOne(x => x.Service).WithMany(x => x.BranchServices).HasForeignKey(x => x.ServiceId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<ServiceResource>().HasIndex(x => new { x.ServiceId, x.ResourceId }).IsUnique();
        builder.Entity<ServiceResource>().HasOne(x => x.Service).WithMany(x => x.ServiceResources).HasForeignKey(x => x.ServiceId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<ServiceResource>().HasOne(x => x.Resource).WithMany(x => x.ServiceResources).HasForeignKey(x => x.ResourceId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<Appointment>().Property(x => x.FinalPrice).HasPrecision(18, 2);
        builder.Entity<Appointment>().Property(x => x.DepositAmount).HasPrecision(18, 2);
        builder.Entity<BusinessGalleryItem>().HasOne(x => x.Business).WithMany(x => x.GalleryItems).HasForeignKey(x => x.BusinessId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<BranchGalleryItem>().HasOne(x => x.Branch).WithMany(x => x.GalleryItems).HasForeignKey(x => x.BranchId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<ResourceGalleryItem>().HasOne(x => x.Resource).WithMany(x => x.GalleryItems).HasForeignKey(x => x.ResourceId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<Appointment>().Property(x => x.Status).HasConversion<string>();
        builder.Entity<Appointment>().HasOne(x => x.Branch).WithMany()
            .HasForeignKey(x => x.BranchId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<Appointment>().HasOne(x => x.Service).WithMany()
            .HasForeignKey(x => x.ServiceId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<Appointment>().HasOne(x => x.Resource).WithMany()
            .HasForeignKey(x => x.ResourceId).OnDelete(DeleteBehavior.SetNull);
        builder.Entity<Appointment>().HasOne(x => x.Customer).WithMany()
            .HasForeignKey(x => x.CustomerId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<Appointment>().HasIndex(x => new { x.BranchId, x.StartsAt });
        // جست‌وجوی تداخل زمانی ارائه‌دهنده و فهرست نوبت‌های مشتری هر دو روی این ستون‌ها هستند.
        builder.Entity<Appointment>().HasIndex(x => new { x.ResourceId, x.StartsAt });
        builder.Entity<Appointment>().HasIndex(x => new { x.CustomerId, x.StartsAt });
        builder.Entity<Appointment>().ToTable(t =>
        {
            t.HasCheckConstraint("CK_Appointments_TimeRange", "\"EndsAt\" > \"StartsAt\"");
            t.HasCheckConstraint("CK_Appointments_FinalPrice", "\"FinalPrice\" >= 0");
        });
        builder.Entity<AppointmentService>().Property(x => x.Price).HasPrecision(18, 2);
        builder.Entity<AppointmentService>().HasIndex(x => new { x.AppointmentId, x.ServiceId }).IsUnique();
        builder.Entity<AppointmentService>().HasOne(x => x.Appointment).WithMany(x => x.Services).HasForeignKey(x => x.AppointmentId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<AppointmentService>().HasOne(x => x.Service).WithMany().HasForeignKey(x => x.ServiceId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<BranchMembership>().HasIndex(x => new { x.BranchId, x.UserId }).IsUnique();
        builder.Entity<BranchMembership>().HasOne(x => x.Branch).WithMany(x => x.Memberships)
            .HasForeignKey(x => x.BranchId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<BranchMembership>().HasOne(x => x.User).WithMany(x => x.BranchMemberships)
            .HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<AvailabilityRule>().HasOne(x => x.Business).WithMany(x => x.AvailabilityRules)
            .HasForeignKey(x => x.BusinessId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<AvailabilityRule>().HasOne(x => x.Branch).WithMany(x => x.AvailabilityRules)
            .HasForeignKey(x => x.BranchId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<AvailabilityRule>().HasOne(x => x.Resource).WithMany(x => x.AvailabilityRules)
            .HasForeignKey(x => x.ResourceId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<AvailabilityRule>().HasIndex(x => new { x.BusinessId, x.BranchId, x.ResourceId, x.EffectiveDate, x.DayOfWeek, x.StartsAt });
        builder.Entity<Review>().Property(x => x.Status).HasConversion<string>();
        builder.Entity<Review>().HasIndex(x => new { x.BusinessId, x.Status });
        builder.Entity<Review>().HasIndex(x => x.AppointmentId).IsUnique();
        builder.Entity<Review>().HasOne(x => x.Business).WithMany(x => x.Reviews)
            .HasForeignKey(x => x.BusinessId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<Review>().HasOne(x => x.Branch).WithMany(x => x.Reviews)
            .HasForeignKey(x => x.BranchId).OnDelete(DeleteBehavior.SetNull);
        builder.Entity<Review>().HasOne(x => x.Customer).WithMany(x => x.Reviews)
            .HasForeignKey(x => x.CustomerId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<Review>().HasOne(x => x.Appointment).WithMany()
            .HasForeignKey(x => x.AppointmentId).OnDelete(DeleteBehavior.SetNull);
        builder.Entity<Review>().ToTable(t => t.HasCheckConstraint("CK_Reviews_Rating", "\"Rating\" BETWEEN 1 AND 5"));

        // [feature] امتیازدهی مجموعه به سرویس‌گیرنده.
        builder.Entity<CustomerReview>().HasIndex(x => x.AppointmentId).IsUnique();
        builder.Entity<CustomerReview>().HasIndex(x => new { x.BusinessId, x.CustomerId });
        builder.Entity<CustomerReview>().HasOne(x => x.Appointment).WithMany()
            .HasForeignKey(x => x.AppointmentId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<CustomerReview>().HasOne(x => x.Business).WithMany()
            .HasForeignKey(x => x.BusinessId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<CustomerReview>().HasOne(x => x.Customer).WithMany()
            .HasForeignKey(x => x.CustomerId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<CustomerReview>().HasOne(x => x.Author).WithMany()
            .HasForeignKey(x => x.AuthorId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<CustomerReview>()
            .ToTable(t => t.HasCheckConstraint("CK_CustomerReviews_Rating", "\"Rating\" BETWEEN 1 AND 5"));

        // [feature] درخواست‌های ارتقا و ثبت کسب‌وکار.
        builder.Entity<BusinessRequest>().Property(x => x.Status).HasConversion<string>();
        builder.Entity<BusinessRequest>().HasOne(x => x.User).WithMany()
            .HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<BusinessRequest>().HasOne(x => x.ApprovedBusiness).WithMany()
            .HasForeignKey(x => x.ApprovedBusinessId).OnDelete(DeleteBehavior.SetNull);
        builder.Entity<BusinessRequest>().HasIndex(x => new { x.UserId, x.Status });
        builder.Entity<BusinessRequest>().HasIndex(x => new { x.Status, x.CreatedAt });
        builder.Entity<BusinessRequest>().Property(x => x.BasePrice).HasPrecision(18, 2);
        builder.Entity<BusinessRequest>().Property(x => x.ExtraBranchPrice).HasPrecision(18, 2);
        builder.Entity<BusinessRequest>().Property(x => x.TotalFee).HasPrecision(18, 2);
        builder.Entity<PlatformPricingSettings>().Property(x => x.BaseBusinessPrice).HasPrecision(18, 2);
        builder.Entity<PlatformPricingSettings>().Property(x => x.ExtraBranchPrice).HasPrecision(18, 2);

        builder.Entity<AdminBroadcastMessage>().HasOne(x => x.Sender).WithMany()
            .HasForeignKey(x => x.SenderId).OnDelete(DeleteBehavior.Restrict);
        builder.Entity<AdminBroadcastMessage>().HasOne(x => x.TargetUser).WithMany()
            .HasForeignKey(x => x.TargetUserId).OnDelete(DeleteBehavior.SetNull);

        builder.Entity<AdminMessageRead>().HasOne(x => x.Message).WithMany()
            .HasForeignKey(x => x.MessageId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<AdminMessageRead>().HasOne(x => x.User).WithMany()
            .HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.Cascade);
        builder.Entity<AdminMessageRead>().HasIndex(x => new { x.MessageId, x.UserId }).IsUnique();

        builder.Entity<PasswordResetRequest>().Property(x => x.Status).HasConversion<string>();
        builder.Entity<PasswordResetRequest>().HasOne(x => x.User).WithMany()
            .HasForeignKey(x => x.UserId).OnDelete(DeleteBehavior.SetNull);
        builder.Entity<PasswordResetRequest>().HasIndex(x => x.Status);
        builder.Entity<PasswordResetRequest>().HasIndex(x => x.CreatedAt);

        foreach (var entityType in builder.Model.GetEntityTypes()
                     .Where(x => typeof(Entity).IsAssignableFrom(x.ClrType)))
        {
            var parameter = System.Linq.Expressions.Expression.Parameter(entityType.ClrType, "entity");
            var deletedAt = System.Linq.Expressions.Expression.Property(parameter, nameof(Entity.DeletedAt));
            // Keep the null constant typed to the nullable column. EF can otherwise
            // fold a repeated explicit soft-delete predicate into WHERE FALSE.
            var filter = System.Linq.Expressions.Expression.Lambda(
                System.Linq.Expressions.Expression.Equal(deletedAt, System.Linq.Expressions.Expression.Constant(null, typeof(DateTimeOffset?))),
                parameter);
            builder.Entity(entityType.ClrType).HasQueryFilter(filter);
        }

        // Active catalog graphs must not expose descendants of suspended businesses.
        // Historical appointment/review readers explicitly opt out and retain their own soft-delete filter.
        builder.Entity<Branch>().HasQueryFilter(x => x.DeletedAt == null && x.Business.DeletedAt == null);
        builder.Entity<Service>().HasQueryFilter(x => x.DeletedAt == null && x.Business.DeletedAt == null);
        builder.Entity<Resource>().HasQueryFilter(x => x.DeletedAt == null
            && x.Branch.DeletedAt == null && x.Branch.Business.DeletedAt == null
            && (x.UserId == null || (x.User != null
                && (!x.User.LockoutEnabled || x.User.LockoutEnd == null || x.User.LockoutEnd <= DateTimeOffset.UtcNow)
                && x.Branch.Memberships.Any(m => m.DeletedAt == null && m.UserId == x.UserId
                    && (m.Role.Contains(AppRoles.Owner) || m.Role.Contains(AppRoles.Manager) || m.Role.Contains(AppRoles.Staff))))));
        builder.Entity<BranchMembership>().HasQueryFilter(x => x.DeletedAt == null
            && x.Branch.DeletedAt == null && x.Branch.Business.DeletedAt == null);
        builder.Entity<BranchService>().HasQueryFilter(x => x.DeletedAt == null
            && x.Branch.DeletedAt == null && x.Branch.Business.DeletedAt == null
            && x.Service.DeletedAt == null && x.Service.Business.DeletedAt == null
            && x.Branch.BusinessId == x.Service.BusinessId);
        builder.Entity<ServiceResource>().HasQueryFilter(x => x.DeletedAt == null
            && x.Service.DeletedAt == null && x.Service.Business.DeletedAt == null
            && x.Resource.DeletedAt == null && x.Resource.Branch.DeletedAt == null
            && x.Resource.Branch.Business.DeletedAt == null
            && x.Resource.Branch.BusinessId == x.Service.BusinessId);
        builder.Entity<BusinessGalleryItem>().HasQueryFilter(x => x.DeletedAt == null && x.Business.DeletedAt == null);
        builder.Entity<BranchGalleryItem>().HasQueryFilter(x => x.DeletedAt == null && x.Branch.DeletedAt == null && x.Branch.Business.DeletedAt == null);
        builder.Entity<ResourceGalleryItem>().HasQueryFilter(x => x.DeletedAt == null && x.Resource.DeletedAt == null && x.Resource.Branch.DeletedAt == null && x.Resource.Branch.Business.DeletedAt == null);
        builder.Entity<AvailabilityRule>().HasQueryFilter(x => x.DeletedAt == null && x.Business.DeletedAt == null
            && (x.BranchId == null || (x.Branch != null && x.Branch.DeletedAt == null && x.Branch.BusinessId == x.BusinessId))
            && (x.ResourceId == null || (x.Resource != null && x.Resource.DeletedAt == null
                && x.Resource.Branch.DeletedAt == null && x.Resource.Branch.BusinessId == x.BusinessId
                && (x.BranchId == null || x.Resource.BranchId == x.BranchId))));
    }

    public async Task<PlatformPricingSettings> GetPlatformPricingAsync(CancellationToken ct = default)
    {
        var settings = await PlatformPricingSettings.FirstOrDefaultAsync(ct);
        if (settings is null)
        {
            settings = new PlatformPricingSettings();
            PlatformPricingSettings.Add(settings);
            await SaveChangesAsync(ct);
        }
        return settings;
    }
}