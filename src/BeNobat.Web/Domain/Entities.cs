using Microsoft.AspNetCore.Identity;

namespace BeNobat.Web.Domain;

public abstract class Entity
{
    public Guid Id { get; init; } = Guid.CreateVersion7();
    public DateTimeOffset CreatedAt { get; init; } = DateTimeOffset.UtcNow;
    public DateTimeOffset UpdatedAt { get; set; } = DateTimeOffset.UtcNow;
    public DateTimeOffset? DeletedAt { get; set; }
}

public sealed class AppUser : IdentityUser<Guid>
{
    public string DisplayName { get; set; } = string.Empty;

    // [fix] عکس پروفایل داخل دیتابیس نگهداری می‌شود. نوشتن روی فایل‌سیستم در
    // کانتینر (که با کاربر غیر root اجرا می‌شود) مجوز ندارد و با هر بازساخت
    // image هم پاک می‌شد.
    public string? AvatarContentType { get; set; }
    public byte[]? AvatarData { get; set; }

    public ICollection<BranchMembership> BranchMemberships { get; } = [];
    public ICollection<Review> Reviews { get; } = [];
}

public interface ISocialMediaHolder
{
    string? Telegram { get; set; }
    string? Instagram { get; set; }
    string? WhatsApp { get; set; }
    string? Eitaa { get; set; }
    string? Bale { get; set; }
    string? Rubika { get; set; }
    string? LinkedIn { get; set; }
    string? Twitter { get; set; }
    string? Aparat { get; set; }
    string? Website { get; set; }
}

public sealed class Business : Entity, ISocialMediaHolder
{
    public int CancellationNoticeMinutes { get; set; } = 120;
    public int MaxAdvanceDays { get; set; } = BookingPolicy.MaxAdvanceDays;

    public required string Name { get; set; }
    public string Slug { get; set; } = string.Empty;
    public string Category { get; set; } = "عمومی";
    public string City { get; set; } = "تهران";
    public string Description { get; set; } = string.Empty;

    public string? Telegram { get; set; }
    public string? Instagram { get; set; }
    public string? WhatsApp { get; set; }
    public string? Eitaa { get; set; }
    public string? Bale { get; set; }
    public string? Rubika { get; set; }
    public string? LinkedIn { get; set; }
    public string? Twitter { get; set; }
    public string? Aparat { get; set; }
    public string? Website { get; set; }

    /// <summary>
    /// اگر درست باشد نوبت‌های تازه «در انتظار تأیید» ثبت می‌شوند و مجموعه باید آن‌ها را
    /// تأیید کند؛ در غیر این صورت نوبت بلافاصله «تأیید شده» است.
    /// </summary>
    public bool RequiresApproval { get; set; } = true;

    public ICollection<Branch> Branches { get; } = [];
    public ICollection<Service> Services { get; } = [];
    public ICollection<AvailabilityRule> AvailabilityRules { get; } = [];
    public ICollection<Review> Reviews { get; } = [];
    public string? AvatarContentType { get; set; }
    public byte[]? AvatarData { get; set; }
    public string? HeaderContentType { get; set; }
    public byte[]? HeaderData { get; set; }

    public int? DepositPercentage { get; set; }
    public string? DepositCardNumber { get; set; }
    public string? DepositIban { get; set; }
    public string? DepositAccountHolder { get; set; }

    public ICollection<BusinessGalleryItem> GalleryItems { get; } = [];

    public string PlanType { get; set; } = "Trial7Days";
    public DateTimeOffset? PlanStartedAt { get; set; } = DateTimeOffset.UtcNow;
    public DateTimeOffset? PlanExpiresAt { get; set; } = DateTimeOffset.UtcNow.AddDays(7);

    public bool IsPlanExpired => PlanExpiresAt.HasValue && PlanExpiresAt.Value < DateTimeOffset.UtcNow;
    public int? DaysUntilPlanExpiration => PlanExpiresAt.HasValue ? (int)Math.Ceiling((PlanExpiresAt.Value - DateTimeOffset.UtcNow).TotalDays) : null;
}

public enum CategoryKind { Business, Service }

public sealed class CategoryDefinition : Entity
{
    public required string Name { get; set; }
    public CategoryKind Kind { get; set; }
    public int SortOrder { get; set; }
    public bool IsActive { get; set; } = true;
}

public sealed class FavoriteBusiness : Entity
{
    public Guid UserId { get; set; }
    public Guid BusinessId { get; set; }
    public AppUser User { get; set; } = null!;
    public Business Business { get; set; } = null!;
}

public sealed class Branch : Entity, ISocialMediaHolder
{
    public int? CancellationNoticeMinutes { get; set; }
    public int? MaxAdvanceDays { get; set; }

    public Guid BusinessId { get; set; }
    public required string Name { get; set; }
    public string Address { get; set; } = string.Empty;
    public string? Phone { get; set; }
    public double? Latitude { get; set; }
    public double? Longitude { get; set; }
    public string TimeZoneId { get; set; } = "Asia/Tehran";
    public int OpenHour { get; set; } = 9;
    public int CloseHour { get; set; } = 18;
    public bool IsApproved { get; set; } = true;
    public string? InviteCode { get; set; }
    public Business Business { get; set; } = null!;
    public ICollection<Resource> Resources { get; } = [];

    public string? Telegram { get; set; }
    public string? Instagram { get; set; }
    public string? WhatsApp { get; set; }
    public string? Eitaa { get; set; }
    public string? Bale { get; set; }
    public string? Rubika { get; set; }
    public string? LinkedIn { get; set; }
    public string? Twitter { get; set; }
    public string? Aparat { get; set; }
    public string? Website { get; set; }

    // [fix] این سه نویگیشن در AppDbContext با WithMany(...) استفاده شده بودند
    // ولی روی موجودیت تعریف نشده بودند؛ پروژه کامپایل نمی‌شد.
    public ICollection<BranchMembership> Memberships { get; } = [];
    public ICollection<AvailabilityRule> AvailabilityRules { get; } = [];
    public ICollection<Review> Reviews { get; } = [];
    public string? AvatarContentType { get; set; }
    public byte[]? AvatarData { get; set; }
    public string? HeaderContentType { get; set; }
    public byte[]? HeaderData { get; set; }

    public int? DepositPercentage { get; set; }
    public string? DepositCardNumber { get; set; }
    public string? DepositIban { get; set; }
    public string? DepositAccountHolder { get; set; }

    public decimal? Fee { get; set; }
    public string? ReceiptImageContentType { get; set; }
    public byte[]? ReceiptImageData { get; set; }
    public string? ReceiptTrackingCode { get; set; }
    public DateTimeOffset? ReceiptUploadedAt { get; set; }

    public bool IsActive { get; set; } = true;
    public string? PlanType { get; set; }
    public DateTimeOffset? PlanStartedAt { get; set; }
    public DateTimeOffset? PlanExpiresAt { get; set; }
    public DateTimeOffset? PausedAt { get; set; }

    public bool IsPlanExpired => (PlanExpiresAt.HasValue && PlanExpiresAt.Value < DateTimeOffset.UtcNow) || (Business != null && Business.IsPlanExpired);

    public ICollection<BranchService> BranchServices { get; } = [];
    public ICollection<BranchGalleryItem> GalleryItems { get; } = [];
}

public sealed class Service : Entity
{
    public int? CancellationNoticeMinutes { get; set; }
    public int SortOrder { get; set; }

    public Guid BusinessId { get; set; }
    public Guid? CatalogItemId { get; set; }
    public required string Name { get; set; }
    public string Description { get; set; } = string.Empty;
    public int DurationMinutes { get; set; } = 30;
    public decimal Price { get; set; }
    public string Currency { get; set; } = "IRR";
    public Business Business { get; set; } = null!;
    public ServiceCatalogItem? CatalogItem { get; set; }
    public ICollection<BranchService> BranchServices { get; } = [];
    public ICollection<ServiceResource> ServiceResources { get; } = [];
}

/// <summary>تعریف استاندارد و سراسری یک نوع خدمت؛ قیمت و مدت نهایی همچنان متعلق به کسب‌وکار است.</summary>
public sealed class ServiceCatalogItem : Entity
{
    public required string Name { get; set; }
    public string Slug { get; set; } = string.Empty;
    public string Category { get; set; } = "عمومی";
    public string Description { get; set; } = string.Empty;
    public int SuggestedDurationMinutes { get; set; } = 30;
    public bool IsPublished { get; set; } = true;
    public ICollection<Service> BusinessServices { get; } = [];
}

/// <summary>فعال‌بودن و قیمت یک خدمت در یک شعبه.</summary>
public sealed class BranchService : Entity
{
    public int? CancellationNoticeMinutes { get; set; }

    public Guid BranchId { get; set; }
    public Guid ServiceId { get; set; }
    public decimal? Price { get; set; }
    public Branch Branch { get; set; } = null!;
    public Service Service { get; set; } = null!;
}

/// <summary>کارمند/منبعی که مجاز به ارائه‌ی خدمت در همان شعبه است.</summary>
public sealed class ServiceResource : Entity
{
    public Guid ServiceId { get; set; }
    public Guid ResourceId { get; set; }
    public Service Service { get; set; } = null!;
    public Resource Resource { get; set; } = null!;
}

public sealed class Resource : Entity
{
    public Guid BranchId { get; set; }
    public required string Name { get; set; }
    public string Kind { get; set; } = "staff";

    // [fix] منبع از نوع «عضو تیم» حالا می‌تواند به یک حساب کاربری واقعی وصل شود
    // تا در صفحه‌ی شعب از لیست کشویی انتخاب شود، نه به‌صورت متن آزاد.
    public Guid? UserId { get; set; }
    public AppUser? User { get; set; }

    public Branch Branch { get; set; } = null!;
    public ICollection<ServiceResource> ServiceResources { get; } = [];
    public string? AvatarContentType { get; set; }
    public byte[]? AvatarData { get; set; }

    public ICollection<AvailabilityRule> AvailabilityRules { get; } = [];
    public ICollection<ResourceGalleryItem> GalleryItems { get; } = [];
}

public sealed class Appointment : Entity
{
    public Guid BranchId { get; set; }
    public Guid ServiceId { get; set; }
    public Guid? ResourceId { get; set; }
    public Guid CustomerId { get; set; }
    public DateTimeOffset StartsAt { get; set; }
    public DateTimeOffset EndsAt { get; set; }
    public AppointmentStatus Status { get; set; } = AppointmentStatus.Pending;
    public decimal FinalPrice { get; set; }
    public string Currency { get; set; } = "IRR";

    public bool DepositRequired { get; set; }
    public int DepositPercentage { get; set; }
    public decimal DepositAmount { get; set; }
    public string? DepositReceiptContentType { get; set; }
    public byte[]? DepositReceiptData { get; set; }
    public string? DepositTrackingCode { get; set; }
    public DateTimeOffset? DepositPaidAt { get; set; }

    /// <summary>توضیح اختیاری مشتری هنگام رزرو (مثلاً حساسیت‌ها یا درخواست خاص).</summary>
    public string CustomerNote { get; set; } = string.Empty;

    /// <summary>
    /// «تحمل زمانی»: خدمت این‌قدر دقیقه بلندتر از بازه‌ی رزروشده (StartsAt..EndsAt) است و در فاصله‌ی
    /// بین نوبت‌ها جذب می‌شود. نوبتی که این مقدار را دارد همیشه «در انتظار تأیید» ثبت می‌شود تا شعبه
    /// زمان نهایی را مشخص کند. EndsAt همان پایان بازه‌ی رزروشده است (برای هم‌پوشان نشدن نوبت‌ها).
    /// </summary>
    public int OverrunMinutes { get; set; }

    /// <summary>زمان اولیه‌ی درخواستی مشتری، وقتی شعبه هنگام تأیید زمان را جابه‌جا کرده است.</summary>
    public DateTimeOffset? RequestedStartsAt { get; set; }

    /// <summary>
    /// کد پیگیری قابل‌نمایش؛ از بخش تصادفی انتهای شناسه ساخته می‌شود (ابتدای UUID نسخه ۷
    /// فقط زمان است و کدهای هم‌زمان را شبیه هم می‌کرد). فقط برای نمایش است.
    /// </summary>
    public string TrackingCode => Id.ToString("N")[^8..].ToUpperInvariant();
    public string? CancelledBy { get; set; }

    public Branch Branch { get; set; } = null!;
    public Service Service { get; set; } = null!;
    public Resource? Resource { get; set; }
    public AppUser Customer { get; set; } = null!;
    public ICollection<AppointmentService> Services { get; } = [];
}

/// <summary>آیتم‌های خدمت یک رزرو چندخدمتی با قیمت و مدت تثبیت‌شده.</summary>
public sealed class AppointmentService : Entity
{
    public Guid AppointmentId { get; set; }
    public Guid ServiceId { get; set; }
    public int DurationMinutes { get; set; }
    public decimal Price { get; set; }
    public Appointment Appointment { get; set; } = null!;
    public Service Service { get; set; } = null!;
}

public enum AppointmentStatus { Pending, Confirmed, Completed, Cancelled, NoShow }

public sealed class BranchMembership : Entity
{
    public Guid BranchId { get; set; }
    public Guid UserId { get; set; }
    public string Role { get; set; } = "Staff";
    public Branch Branch { get; set; } = null!;
    public AppUser User { get; set; } = null!;

    public bool HasRole(string role) =>
        Role.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
            .Contains(role, StringComparer.OrdinalIgnoreCase);

    public string[] Roles =>
        Role.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);

    public bool IsOwner => HasRole("Owner");
    public bool IsManager => HasRole("Manager");
    public bool IsStaff => HasRole("Staff");
}

/// <summary>A recurring opening interval. A null BranchId applies to every branch in the business.</summary>
public sealed class AvailabilityRule : Entity
{
    public Guid BusinessId { get; set; }
    public Guid? BranchId { get; set; }
    public Guid? ResourceId { get; set; }
    /// <summary>تاریخ اجرای بازه؛ مقدار خالی فقط برای قواعد هفتگی قدیمی است.</summary>
    public DateOnly? EffectiveDate { get; set; }
    public DayOfWeek DayOfWeek { get; set; }
    public TimeOnly StartsAt { get; set; } = new(9, 0);
    public TimeOnly EndsAt { get; set; } = new(18, 0);
    public bool IsAvailable { get; set; } = true;
    public Business Business { get; set; } = null!;
    public Branch? Branch { get; set; }
    public Resource? Resource { get; set; }
}

/// <summary>نظر مشتری درباره‌ی کسب‌وکار/خدمت.</summary>
public sealed class Review : Entity
{
    public Guid BusinessId { get; set; }
    public Guid? BranchId { get; set; }
    public Guid CustomerId { get; set; }
    public Guid? AppointmentId { get; set; }
    public int Rating { get; set; }
    public string Comment { get; set; } = string.Empty;
    public string? ManagerReply { get; set; }
    public ReviewStatus Status { get; set; } = ReviewStatus.Pending;
    public Business Business { get; set; } = null!;
    public Branch? Branch { get; set; }
    public AppUser Customer { get; set; } = null!;
    public Appointment? Appointment { get; set; }
}

/// <summary>
/// [feature] امتیاز و یادداشت مجموعه درباره‌ی «سرویس‌گیرنده». جدا از Review نگه
/// داشته شده تا جدول نظرهای عمومی دست‌نخورده بماند؛ این رکوردها هرگز برای
/// عموم نمایش داده نمی‌شوند و فقط در پنل مدیریت دیده می‌شوند.
/// </summary>
public sealed class CustomerReview : Entity
{
    public Guid AppointmentId { get; set; }
    public Guid BusinessId { get; set; }
    public Guid CustomerId { get; set; }
    public Guid AuthorId { get; set; }
    public int Rating { get; set; }
    public string Comment { get; set; } = string.Empty;
    public Appointment Appointment { get; set; } = null!;
    public Business Business { get; set; } = null!;
    public AppUser Customer { get; set; } = null!;
    public AppUser Author { get; set; } = null!;
}

public enum ReviewStatus { Pending, Published, Rejected }

public enum BusinessRequestStatus { Pending, Approved, Rejected }

public sealed class RequestedBranchItem
{
    public string Name { get; set; } = string.Empty;
    public string Address { get; set; } = string.Empty;
}

public sealed class PlatformPricingSettings : Entity
{
    public decimal BaseBusinessPrice { get; set; } = 500_000;
    public decimal ExtraBranchPrice { get; set; } = 200_000;
    public string CardNumber { get; set; } = "6037-9918-1234-5678";
    public string Iban { get; set; } = "IR120170000000123456789012";
    public string AccountHolder { get; set; } = "سامانه نوبت‌دهی به‌نوبت";
    public string PaymentInstructions { get; set; } = "لطفاً پس از واریز مبلغ کل به شماره کارت یا شبای فوق، تصویر فیش واریز را در این بخش بارگذاری نمایید.";

    public string Address { get; set; } = "اصفهان، خیابان شریعتی، مجتمع تجاری اداری به‌نوبت، طبقه ۴، واحد ۴۰۲";
    public double? Latitude { get; set; } = 32.6546;
    public double? Longitude { get; set; } = 51.6680;
    public string Phone { get; set; } = "021-91002424";
    public string SupportPhone { get; set; } = "021-91002425";
    public string Mobile { get; set; } = "09134588221";
    public string Email { get; set; } = "support@benobat.ir";
    public string InfoEmail { get; set; } = "info@benobat.ir";
    public string BankName { get; set; } = "بانک ملت";
    public string AccountNumber { get; set; } = "";
    public string WorkingHoursWeekdays { get; set; } = "شنبه تا چهارشنبه: 8:30 الی 18:00";
    public string WorkingHoursThursdays { get; set; } = "پنج‌شنبه‌ها: 8:30 الی 13:00";
    public string WorkingHoursHolidays { get; set; } = "روزهای تعطیل: پشتیبانی آنلاین از طریق تیکت";
    public string Telegram { get; set; } = "benobat_support";
    public string Instagram { get; set; } = "benobat.official";
    public string Eitaa { get; set; } = "benobat_support";
    public string Twitter { get; set; } = "";
    public string Bale { get; set; } = "";
    public string Rubika { get; set; } = "";
    public string WhatsApp { get; set; } = "";
    public string LinkedIn { get; set; } = "";
    public string Aparat { get; set; } = "";
    public string CafeBazaarUrl { get; set; } = "https://cafebazaar.ir/app/com.leon.be_nobat";
    public string MyketUrl { get; set; } = "https://myket.ir/app/com.leon.be_nobat";
    public string DirectApkUrl { get; set; } = "";
    public int DiscountPercent3Months { get; set; } = 10;
    public int DiscountPercent6Months { get; set; } = 20;
    public int DiscountPercent12Months { get; set; } = 30;
}

/// <summary>
/// درخواست ارتقا و ثبت کسب‌وکار توسط کاربر؛ پس از تأیید مدیر کل،
/// کسب‌وکار و شعبه ایجاد شده و کاربر به عنوان مالک (Owner) منتسب می‌شود.
/// </summary>
public sealed class BusinessRequest : Entity
{
    public Guid UserId { get; set; }
    public required string BusinessName { get; set; }
    public string Category { get; set; } = "عمومی";
    public string City { get; set; } = "تهران";
    public string Description { get; set; } = string.Empty;
    public string ContactPhone { get; set; } = string.Empty;
    public string FirstBranchName { get; set; } = "شعبه مرکزی";
    public string FirstBranchAddress { get; set; } = string.Empty;

    public string? AdditionalBranchesJson { get; set; }
    public decimal BasePrice { get; set; } = 500_000;
    public decimal ExtraBranchPrice { get; set; } = 200_000;
    public int TotalBranchesCount { get; set; } = 1;
    public decimal TotalFee { get; set; } = 500_000;
    public string PlanType { get; set; } = "Trial7Days";
    public int PlanDurationMonths { get; set; } = 0;
    public int DiscountPercent { get; set; } = 0;

    public string? ReceiptImageContentType { get; set; }
    public byte[]? ReceiptImageData { get; set; }
    public string? ReceiptTrackingCode { get; set; }
    public DateTimeOffset? ReceiptUploadedAt { get; set; }

    public BusinessRequestStatus Status { get; set; } = BusinessRequestStatus.Pending;
    public string? ReviewNote { get; set; }
    public Guid? ApprovedBusinessId { get; set; }

    public AppUser User { get; set; } = null!;
    public Business? ApprovedBusiness { get; set; }

    public List<RequestedBranchItem> GetAdditionalBranches()
    {
        if (string.IsNullOrWhiteSpace(AdditionalBranchesJson)) return [];
        try
        {
            return System.Text.Json.JsonSerializer.Deserialize<List<RequestedBranchItem>>(AdditionalBranchesJson) ?? [];
        }
        catch
        {
            return [];
        }
    }
}

public sealed class BusinessGalleryItem : Entity
{
    public Guid BusinessId { get; set; }
    public string? Caption { get; set; }
    public int SortOrder { get; set; }
    public string ContentType { get; set; } = "image/jpeg";
    public byte[] ImageData { get; set; } = [];
    public Business Business { get; set; } = null!;
}

public sealed class BranchGalleryItem : Entity
{
    public Guid BranchId { get; set; }
    public string? Caption { get; set; }
    public int SortOrder { get; set; }
    public string ContentType { get; set; } = "image/jpeg";
    public byte[] ImageData { get; set; } = [];
    public Branch Branch { get; set; } = null!;
}

public sealed class ResourceGalleryItem : Entity
{
    public Guid ResourceId { get; set; }
    public string? Caption { get; set; }
    public int SortOrder { get; set; }
    public string ContentType { get; set; } = "image/jpeg";
    public byte[] ImageData { get; set; } = [];
    public Resource Resource { get; set; } = null!;
}

public sealed class ContactMessage : Entity
{
    public Guid? UserId { get; set; }
    public required string Name { get; set; }
    public required string ContactInfo { get; set; }
    public string Subject { get; set; } = "پشتیبانی";
    public required string Message { get; set; }
    public bool IsRead { get; set; } = false;
    public string? AdminReply { get; set; }
    public DateTimeOffset? RepliedAt { get; set; }

    public AppUser? User { get; set; }
}

public sealed class AdminBroadcastMessage : Entity
{
    public Guid SenderId { get; set; }
    public Guid? TargetUserId { get; set; }
    public required string Title { get; set; }
    public required string Content { get; set; }
    public string Priority { get; set; } = "Normal";

    public AppUser Sender { get; set; } = null!;
    public AppUser? TargetUser { get; set; }
}

public sealed class AdminMessageRead : Entity
{
    public Guid MessageId { get; set; }
    public Guid UserId { get; set; }
    public DateTimeOffset ReadAt { get; set; } = DateTimeOffset.UtcNow;

    public AdminBroadcastMessage Message { get; set; } = null!;
    public AppUser User { get; set; } = null!;
}

public enum PasswordResetRequestStatus { Pending, Resolved, Rejected }

public sealed class PasswordResetRequest : Entity
{
    public Guid? UserId { get; set; }
    public string Identifier { get; set; } = string.Empty;
    public string? ContactInfo { get; set; }
    public PasswordResetRequestStatus Status { get; set; } = PasswordResetRequestStatus.Pending;
    public DateTimeOffset? ResolvedAt { get; set; }
    public string? AdminNote { get; set; }

    public AppUser? User { get; set; }
}

public sealed class AppRelease : Entity
{
    public required string VersionName { get; set; }
    public required int VersionCode { get; set; }
    public string ReleaseNotes { get; set; } = string.Empty;
    public bool IsForceUpdate { get; set; }
    public bool IsActive { get; set; } = true;
    public string? ApkFileName { get; set; }
    public long? ApkFileSize { get; set; }
    public string? ApkContentType { get; set; }
    public byte[]? ApkData { get; set; }
    public string? ExternalDownloadUrl { get; set; }
    public string? BazaarPackageName { get; set; } = "com.leon.be_nobat";
}
