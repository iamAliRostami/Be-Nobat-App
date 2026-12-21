using BeNobat.Web.Application;
using BeNobat.Web.Domain;
using BeNobat.Web.Infrastructure;
using BeNobat.Web.Security;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Mvc;
using Microsoft.EntityFrameworkCore;

namespace BeNobat.Web.Api;

public static class CustomerEndpoints
{
    public static RouteGroupBuilder MapCustomerEndpoints(this RouteGroupBuilder root)
    {
        root.MapGet("/slots", async (Guid businessId, Guid branchId, string? serviceIds, Guid? resourceId, DateOnly date, AppointmentBookingService booking, CancellationToken ct) =>
        {
            var ids = ApiResults.ServiceIds(serviceIds);
            if (ids is null) return ApiResults.Error("invalid_input", "Select at least one service.");
            var result = await booking.GetAvailabilityAsync(businessId, branchId, ids, resourceId, date, ct);
            if (!result.Success)
            {
                if (result.Failure == BookingFailure.OutsideHorizon && result.Branch is not null)
                {
                    var maxDays = BookingPolicy.ResolveMaxAdvanceDays(result.Business, result.Branch);
                    return ApiResults.Error("outside_horizon", $"رزرو فقط از امروز تا {maxDays} روز آینده امکان‌پذیر است.", 400);
                }
                if (result.Failure == BookingFailure.NoEligibleProvider && result.Branch is not null)
                {
                    var emptyDepositPct = result.Branch?.DepositPercentage ?? result.Business?.DepositPercentage ?? 0;
                    var emptyDepositAmount = emptyDepositPct > 0 ? Math.Round((result.TotalPrice * emptyDepositPct) / 100m) : 0m;
                    return Results.Ok(new {
                        date,
                        timeZoneId = result.Branch?.TimeZoneId ?? "Asia/Tehran",
                        totalDurationMinutes = result.DurationMinutes,
                        totalPrice = result.TotalPrice,
                        result.Currency,
                        maxAdvanceDays = BookingPolicy.ResolveMaxAdvanceDays(result.Business, result.Branch),
                        depositPercentage = emptyDepositPct,
                        depositAmount = emptyDepositAmount,
                        depositCardNumber = result.Branch?.DepositCardNumber ?? result.Business?.DepositCardNumber,
                        depositIban = result.Branch?.DepositIban ?? result.Business?.DepositIban,
                        depositAccountHolder = result.Branch?.DepositAccountHolder ?? result.Business?.DepositAccountHolder,
                        slots = Array.Empty<SlotDto>()
                    });
                }
                return Failure(result.Failure!.Value);
            }
            var providers = result.Resources.ToDictionary(r => r.Id, r => r.Name);
            var effectiveDepositPct = result.Branch?.DepositPercentage ?? result.Business?.DepositPercentage ?? 0;
            var depositAmount = effectiveDepositPct > 0 ? Math.Round((result.TotalPrice * effectiveDepositPct) / 100m) : 0m;
            var depositCardNumber = result.Branch?.DepositCardNumber ?? result.Business?.DepositCardNumber;
            var depositIban = result.Branch?.DepositIban ?? result.Business?.DepositIban;
            var depositAccountHolder = result.Branch?.DepositAccountHolder ?? result.Business?.DepositAccountHolder;

            var slots = result.AllSlotsByResource.SelectMany(pair => pair.Value.Select(slot => new SlotDto(pair.Key, providers.GetValueOrDefault(pair.Key) ?? "", slot.StartsAt, slot.EndsAt, slot.IsAvailable, slot.Status))).OrderBy(s => s.StartsAt).ThenBy(s => s.ResourceName).ToArray();
            return Results.Ok(new {
                date,
                timeZoneId = result.Branch!.TimeZoneId,
                totalDurationMinutes = result.DurationMinutes,
                totalPrice = result.TotalPrice,
                result.Currency,
                maxAdvanceDays = BookingPolicy.ResolveMaxAdvanceDays(result.Business, result.Branch),
                depositPercentage = effectiveDepositPct,
                depositAmount,
                depositCardNumber,
                depositIban,
                depositAccountHolder,
                slots
            });
        }).AllowAnonymous();
        root.MapGet("/platform-pricing", async (AppDbContext db, CancellationToken ct) =>
        {
            var p = await db.GetPlatformPricingAsync(ct);
            return Results.Ok(new PlatformPricingDto(
                BaseBusinessPrice: (long)Math.Round(p.BaseBusinessPrice),
                ExtraBranchPrice: (long)Math.Round(p.ExtraBranchPrice),
                CardNumber: p.CardNumber,
                Iban: p.Iban,
                AccountHolder: p.AccountHolder,
                PaymentInstructions: p.PaymentInstructions,
                BankName: p.BankName,
                AccountNumber: p.AccountNumber,
                Address: p.Address,
                Latitude: p.Latitude,
                Longitude: p.Longitude,
                Phone: p.Phone,
                SupportPhone: p.SupportPhone,
                Mobile: p.Mobile,
                Email: p.Email,
                InfoEmail: p.InfoEmail,
                WorkingHoursWeekdays: p.WorkingHoursWeekdays,
                WorkingHoursThursdays: p.WorkingHoursThursdays,
                WorkingHoursHolidays: p.WorkingHoursHolidays,
                Telegram: p.Telegram,
                Instagram: p.Instagram,
                Eitaa: p.Eitaa,
                Twitter: p.Twitter,
                Bale: p.Bale,
                Rubika: p.Rubika,
                WhatsApp: p.WhatsApp,
                LinkedIn: p.LinkedIn,
                Aparat: p.Aparat,
                DiscountPercent3Months: p.DiscountPercent3Months,
                DiscountPercent6Months: p.DiscountPercent6Months,
                DiscountPercent12Months: p.DiscountPercent12Months
            ));
        }).AllowAnonymous();
        var customer = root.MapGroup("").RequireAuthorization(new AuthorizeAttribute { AuthenticationSchemes = MobileAuthentication.Scheme });
        customer.MapGet("/favorites", async (ApiScope scope, AppDbContext db, int? page, int? pageSize, CancellationToken ct) =>
        {
            var (p, size) = ApiResults.Pagination(page, pageSize);
            var query = db.Businesses.AsNoTracking().Where(b => db.FavoriteBusinesses.Any(f => f.BusinessId == b.Id && f.UserId == scope.UserId));
            return Results.Ok(new ApiPage<BusinessDto>(await query.OrderBy(b => b.Name).Skip((p - 1) * size).Take(size).Select(PublicEndpoints.BusinessProjection).ToListAsync(ct), p, size, await query.CountAsync(ct)));
        });
        customer.MapPut("/favorites/{businessId:guid}", async (Guid businessId, ApiScope scope, AppDbContext db, CancellationToken ct) =>
        {
            if (!await db.Businesses.AnyAsync(b => b.Id == businessId, ct)) return ApiResults.Error("not_found", "Business was not found.", 404);
            var favorite = await db.FavoriteBusinesses.IgnoreQueryFilters().FirstOrDefaultAsync(f => f.BusinessId == businessId && f.UserId == scope.UserId, ct);
            if (favorite is null) db.FavoriteBusinesses.Add(new FavoriteBusiness { BusinessId = businessId, UserId = scope.UserId });
            else { favorite.DeletedAt = null; favorite.UpdatedAt = DateTimeOffset.UtcNow; }
            await db.SaveChangesAsync(ct); return Results.NoContent();
        });
        customer.MapDelete("/favorites/{businessId:guid}", async (Guid businessId, ApiScope scope, AppDbContext db, CancellationToken ct) =>
        {
            await db.FavoriteBusinesses.Where(f => f.BusinessId == businessId && f.UserId == scope.UserId).ExecuteDeleteAsync(ct);
            return Results.NoContent();
        });
        customer.MapPost("/appointments", async (BookingInput input, ApiScope scope, AppointmentBookingService booking, AppDbContext db, CancellationToken ct) =>
        {
            var result = await booking.BookAsync(scope.UserId, new AppointmentBookingRequest(input.BusinessId, input.BranchId, input.ServiceIds ?? [], input.ResourceId, input.StartsAt,
                input.PhoneNumber, input.CustomerNote, input.TermsAccepted, input.ExpectedPrice, input.ExpectedDurationMinutes,
                DepositTrackingCode: input.DepositTrackingCode, DepositReceiptBase64: input.DepositReceiptBase64,
                DepositReceiptContentType: input.DepositReceiptContentType), ct);
            if (!result.Success) return Failure(result.Failure!.Value);
            var dto = await AppointmentDetail(db, result.Appointment!.Id, scope.UserId, ct);
            return Results.Created($"/api/v1/appointments/{result.Appointment.Id}", dto);
        }).WithMetadata(new RequestSizeLimitAttribute(10 * 1024 * 1024));
        customer.MapGet("/appointments", async (ApiScope scope, AppDbContext db, int? page, int? pageSize, string? status, CancellationToken ct) =>
        {
            var query = History(db).Where(a => a.CustomerId == scope.UserId);
            if (!string.IsNullOrEmpty(status))
            {
                if (!Enum.TryParse<AppointmentStatus>(status, true, out var value) || !Enum.IsDefined(value) || int.TryParse(status, out _)) return ApiResults.Error("invalid_input", "Appointment status is invalid.");
                query = query.Where(a => a.Status == value);
            }
            var (p, size) = ApiResults.Pagination(page, pageSize);
            var total = await query.CountAsync(ct);
            var appointments = await query.OrderByDescending(a => a.StartsAt).ThenBy(a => a.Id).Skip((p - 1) * size).Take(size).ToListAsync(ct);
            var ids = appointments.Select(a => a.Id).ToArray();
            var reviews = await db.Reviews.IgnoreQueryFilters().AsNoTracking().Where(r => r.CustomerId == scope.UserId && r.AppointmentId != null && ids.Contains(r.AppointmentId.Value)).ToDictionaryAsync(r => r.AppointmentId!.Value, r => r.Id, ct);
            return Results.Ok(new ApiPage<AppointmentDto>(appointments.Select(a => ToDto(a, reviews.GetValueOrDefault(a.Id) is var review && review != Guid.Empty ? review : null)).ToArray(), p, size, total));
        });
        customer.MapGet("/appointments/{appointmentId:guid}", async (Guid appointmentId, ApiScope scope, AppDbContext db, CancellationToken ct) =>
        {
            var dto = await AppointmentDetail(db, appointmentId, scope.UserId, ct);
            return dto is null ? ApiResults.Error("not_found", "Appointment was not found.", 404) : Results.Ok(dto);
        });
        customer.MapGet("/appointments/{appointmentId:guid}/receipt", AppointmentReceiptEndpoints.Get);
        customer.MapPost("/appointments/{appointmentId:guid}/cancel", async (Guid appointmentId, ApiScope scope, AppDbContext db, CancellationToken ct) =>
        {
            var now = DateTimeOffset.UtcNow;
            var count = await CustomerCancellation.Eligible(db, db.Appointments.IgnoreQueryFilters().Where(a => a.DeletedAt == null && a.Id == appointmentId && a.CustomerId == scope.UserId), now)
                .ExecuteUpdateAsync(update => update.SetProperty(a => a.Status, AppointmentStatus.Cancelled).SetProperty(a => a.CancelledBy, "مشتری").SetProperty(a => a.UpdatedAt, now), ct);
            if (count == 0)
            {
                var exists = await db.Appointments.IgnoreQueryFilters().AnyAsync(a => a.DeletedAt == null && a.Id == appointmentId && a.CustomerId == scope.UserId, ct);
                return ApiResults.Error(exists ? "cancellation_unavailable" : "not_found", exists ? "The cancellation deadline has passed or this appointment has a final status." : "Appointment was not found.", exists ? 409 : 404);
            }
            return Results.Ok(await AppointmentDetail(db, appointmentId, scope.UserId, ct));
        });
        customer.MapPost("/appointments/{appointmentId:guid}/review", async (Guid appointmentId, ReviewInput input, ApiScope scope, AppDbContext db, CancellationToken ct) =>
        {
            if (input.Rating is < 1 or > 5 || (input.Comment?.Length ?? 0) > 2000) return ApiResults.Error("invalid_input", "Rating must be between 1 and 5 and the comment under 2000 characters.");
            var appointment = await db.Appointments.Include(a => a.Branch).ThenInclude(b => b.Business).FirstOrDefaultAsync(a => a.Id == appointmentId && a.CustomerId == scope.UserId, ct);
            if (appointment is null || appointment.Branch.DeletedAt != null || appointment.Branch.Business.DeletedAt != null) return ApiResults.Error("not_found", "Appointment was not found.", 404);
            if (!BookingPolicy.CanCustomerReview(appointment, DateTimeOffset.UtcNow)) return ApiResults.Error("review_unavailable", "A review is available after the completed appointment.", 409);
            if (await db.Reviews.IgnoreQueryFilters().AnyAsync(r => r.AppointmentId == appointmentId, ct)) return ApiResults.Error("review_exists", "This appointment already has a review.", 409);
            var review = new Review { AppointmentId = appointmentId, BusinessId = appointment.Branch.BusinessId, BranchId = appointment.BranchId, CustomerId = scope.UserId, Rating = input.Rating, Comment = input.Comment?.Trim() ?? "", Status = ReviewStatus.Pending };
            db.Reviews.Add(review); await db.SaveChangesAsync(ct);
            return Results.Created($"/api/v1/appointments/{appointmentId}", new { review.Id, review.Rating, review.Comment, status = review.Status.ToString(), review.CreatedAt });
        });
        customer.MapGet("/business-request", async (ApiScope scope, AppDbContext db, CancellationToken ct) =>
        {
            var req = await db.BusinessRequests.Include(r => r.User).AsNoTracking().Where(x => x.UserId == scope.UserId).OrderByDescending(x => x.CreatedAt).FirstOrDefaultAsync(ct);
            return req is null ? Results.Ok((BusinessRequestDto?)null) : Results.Ok(ManagementEndpoints.ToBusinessRequestDto(req));
        });
        customer.MapPost("/business-request", async (BusinessRequestInput input, ApiScope scope, AppDbContext db, Microsoft.AspNetCore.Identity.UserManager<AppUser> users, CancellationToken ct) =>
        {
            if (string.IsNullOrWhiteSpace(input.BusinessName)) return ApiResults.Error("invalid_input", "نام کسب‌وکار الزامی است.");
            var hasPending = await db.BusinessRequests.AnyAsync(x => x.UserId == scope.UserId && x.Status == BusinessRequestStatus.Pending, ct);
            if (hasPending) return ApiResults.Error("conflict", "شما یک درخواست در حال بررسی دارید.", 409);
            var user = await users.FindByIdAsync(scope.UserId.ToString());
            if (user is null) return ApiResults.Error("unauthorized", "کاربر یافت نشد.", 401);

            var pricing = await db.GetPlatformPricingAsync(ct);
            var branches = input.AdditionalBranches?
                .Where(b => !string.IsNullOrWhiteSpace(b.Name))
                .Select(b => new RequestedBranchItem { Name = b.Name.Trim(), Address = b.Address?.Trim() ?? "" })
                .ToList() ?? [];
            var additionalJson = branches.Count > 0 ? System.Text.Json.JsonSerializer.Serialize(branches) : null;
            var totalBranches = 1 + branches.Count;
            var planType = string.IsNullOrWhiteSpace(input.PlanType) ? "Trial7Days" : input.PlanType.Trim();
            var planDurationMonths = planType switch
            {
                "Monthly" => 1,
                "Quarterly" => 3,
                "SemiAnnual" => 6,
                "Annual" => 12,
                _ => 0
            };
            var discountPercent = planType switch
            {
                "Monthly" => 0,
                "Quarterly" => pricing.DiscountPercent3Months,
                "SemiAnnual" => pricing.DiscountPercent6Months,
                "Annual" => pricing.DiscountPercent12Months,
                _ => 0
            };
            var monthly = pricing.BaseBusinessPrice + (pricing.ExtraBranchPrice * branches.Count);
            var totalFee = planType switch
            {
                "Trial7Days" => 0m,
                "Monthly" => monthly,
                "Quarterly" => (monthly * 3m) * (100 - pricing.DiscountPercent3Months) / 100m,
                "SemiAnnual" => (monthly * 6m) * (100 - pricing.DiscountPercent6Months) / 100m,
                "Annual" => (monthly * 12m) * (100 - pricing.DiscountPercent12Months) / 100m,
                _ => monthly
            };

            var req = new BusinessRequest
            {
                UserId = scope.UserId,
                BusinessName = input.BusinessName.Trim(),
                Category = string.IsNullOrWhiteSpace(input.Category) ? "عمومی" : input.Category.Trim(),
                City = string.IsNullOrWhiteSpace(input.City) ? "تهران" : input.City.Trim(),
                Description = input.Description?.Trim() ?? "",
                ContactPhone = string.IsNullOrWhiteSpace(input.ContactPhone) ? (user.PhoneNumber ?? "") : input.ContactPhone.Trim(),
                FirstBranchName = string.IsNullOrWhiteSpace(input.FirstBranchName) ? "شعبه مرکزی" : input.FirstBranchName.Trim(),
                FirstBranchAddress = input.FirstBranchAddress?.Trim() ?? "",
                AdditionalBranchesJson = additionalJson,
                PlanType = planType,
                PlanDurationMonths = planDurationMonths,
                DiscountPercent = discountPercent,
                BasePrice = pricing.BaseBusinessPrice,
                ExtraBranchPrice = pricing.ExtraBranchPrice,
                TotalBranchesCount = totalBranches,
                TotalFee = totalFee,
                Status = BusinessRequestStatus.Pending,
            };
            db.BusinessRequests.Add(req);
            await db.SaveChangesAsync(ct);
            return Results.Created($"/api/v1/business-request/{req.Id}", ManagementEndpoints.ToBusinessRequestDto(req, user.DisplayName, user.Email, user.PhoneNumber));
        });
        customer.MapPost("/business-request/receipt", async (ReceiptUploadInput input, ApiScope scope, AppDbContext db, CancellationToken ct) =>
        {
            var rawData = input.EffectiveData;
            if (string.IsNullOrWhiteSpace(rawData)) return ApiResults.Error("invalid_input", "تصویر فیش الزامی است.");
            var req = await db.BusinessRequests.Include(r => r.User).Where(x => x.UserId == scope.UserId && x.Status == BusinessRequestStatus.Pending)
                .OrderByDescending(x => x.CreatedAt)
                .FirstOrDefaultAsync(ct);
            if (req is null) return ApiResults.Error("not_found", "درخواست فعالی برای ارسال فیش یافت نشد.", 404);

            byte[] bytes;
            try
            {
                bytes = Convert.FromBase64String(rawData);
            }
            catch
            {
                return ApiResults.Error("invalid_input", "فرمت تصویر فیش نامعتبر است.");
            }

            req.ReceiptImageData = bytes;
            req.ReceiptImageContentType = string.IsNullOrWhiteSpace(input.ContentType) ? "image/jpeg" : input.ContentType.Trim();
            req.ReceiptTrackingCode = input.TrackingCode?.Trim();
            req.ReceiptUploadedAt = DateTimeOffset.UtcNow;
            req.UpdatedAt = DateTimeOffset.UtcNow;

            await db.SaveChangesAsync(ct);
            return Results.Ok(ManagementEndpoints.ToBusinessRequestDto(req, req.User?.DisplayName, req.User?.Email, req.User?.PhoneNumber));
        });
        return root;
    }
    public static IResult Failure(BookingFailure failure)
    {
        var (code, msg) = failure switch
        {
            BookingFailure.InvalidRequest => ("invalid_input", "اطلاعات ارسالی نامعتبر است."),
            BookingFailure.TermsNotAccepted => ("terms_required", "پذیرش شرایط و قوانین الزامی است."),
            BookingFailure.InvalidPhone => ("invalid_phone", "شماره تلفن همراه نامعتبر است."),
            BookingFailure.CustomerNotFound => ("unauthorized", "کاربر یافت نشد."),
            BookingFailure.BusinessUnavailable => ("business_unavailable", "کسب‌وکار مورد نظر در دسترس نیست."),
            BookingFailure.BranchUnavailable => ("branch_unavailable", "شعبه مورد نظر در دسترس نیست."),
            BookingFailure.ServiceUnavailable => ("service_unavailable", "خدمات انتخابی در دسترس نیستند."),
            BookingFailure.NoEligibleProvider => ("no_provider", "هیچ ارائه‌دهنده‌ای برای خدمات انتخاب‌شده یافت نشد."),
            BookingFailure.OutsideHorizon => ("outside_horizon", "تاریخ انتخابی خارج از محدوده مجاز نوبت‌دهی است."),
            BookingFailure.TooSoon => ("too_soon", "زمان انتخابی برای رزرو بسیار نزدیک است."),
            BookingFailure.TermsChanged => ("terms_changed", "شرایط نوبت‌دهی تغییر یافته است."),
            BookingFailure.SlotUnavailable => ("slot_unavailable", "نوبت انتخابی دیگر در دسترس نیست یا رزرو شده است."),
            BookingFailure.CustomerOverlap => ("customer_overlap", "شما در این بازه زمانی نوبت فعال دیگری دارید."),
            BookingFailure.ActiveLimitReached => ("active_limit", "سقف تعداد نوبت‌های فعال شما تکمیل شده است."),
            BookingFailure.DepositReceiptRequired => ("deposit_receipt_required", "تصویر فیش بیعانه را الصاق کنید."),
            BookingFailure.InvalidDepositReceipt => ("invalid_deposit_receipt", "تصویر فیش باید JPEG، PNG یا WebP معتبر باشد."),
            BookingFailure.DepositReceiptTooLarge => ("deposit_receipt_too_large", "حجم تصویر فیش نباید بیشتر از ۵ مگابایت باشد."),
            _ => ("invalid_input", "امکان تکمیل رزرو وجود ندارد. لطفاً مجدداً بررسی فرمایید."),
        };
        var status = failure switch
        {
            BookingFailure.CustomerNotFound => 401,
            BookingFailure.DepositReceiptTooLarge => 413,
            BookingFailure.InvalidRequest or BookingFailure.InvalidPhone or BookingFailure.TermsNotAccepted
                or BookingFailure.OutsideHorizon or BookingFailure.TooSoon
                or BookingFailure.DepositReceiptRequired or BookingFailure.InvalidDepositReceipt => 400,
            _ => 409,
        };
        return ApiResults.Error(code, msg, status);
    }
    private static IQueryable<Appointment> History(AppDbContext db) => db.Appointments.IgnoreQueryFilters().AsNoTracking().Where(a => a.DeletedAt == null)
        .Include(a => a.Branch).ThenInclude(b => b.Business).Include(a => a.Branch).ThenInclude(b => b.BranchServices).Include(a => a.Service).Include(a => a.Resource).Include(a => a.Services).ThenInclude(s => s.Service);
    private static async Task<AppointmentDto?> AppointmentDetail(AppDbContext db, Guid id, Guid customer, CancellationToken ct)
    {
        var appointment = await History(db).FirstOrDefaultAsync(a => a.Id == id && a.CustomerId == customer, ct);
        if (appointment is null) return null;
        var review = await db.Reviews.IgnoreQueryFilters().AsNoTracking().Where(r => r.CustomerId == customer && r.AppointmentId == id).Select(r => (Guid?)r.Id).FirstOrDefaultAsync(ct);
        return ToDto(appointment, review);
    }
    private static AppointmentDto ToDto(Appointment a, Guid? review) => new(a.Id, a.Branch.BusinessId, a.Branch.Business.Name, a.BranchId, a.Branch.Name, a.Branch.TimeZoneId,
        a.Services.Count > 0 ? a.Services.Select(s => s.Service.Name).ToArray() : [a.Service.Name], a.ResourceId, a.Resource?.Name, a.StartsAt, a.EndsAt, a.Status.ToString(), a.FinalPrice,
        a.Currency, a.CustomerNote, a.TrackingCode, BookingPolicy.CanCustomerCancel(a, DateTimeOffset.UtcNow), review == null && a.Branch.DeletedAt == null && a.Branch.Business.DeletedAt == null && BookingPolicy.CanCustomerReview(a, DateTimeOffset.UtcNow), review, CancellationPolicy.NoticeMinutes(a), CancellationPolicy.Deadline(a),
        a.DepositRequired, a.DepositPercentage, a.DepositAmount, a.DepositTrackingCode, a.DepositPaidAt,
        a.DepositReceiptData != null, a.DepositReceiptData != null ? AppointmentReceiptEndpoints.ApiUrl(a.Id) : null);
}
public sealed record SlotDto(Guid ResourceId, string ResourceName, DateTimeOffset StartsAt, DateTimeOffset EndsAt, bool IsAvailable = true, string Status = "Available");
public sealed record BookingInput(Guid BusinessId, Guid BranchId, Guid[]? ServiceIds, Guid? ResourceId, DateTimeOffset StartsAt, string? PhoneNumber, string? CustomerNote, bool TermsAccepted, decimal? ExpectedPrice = null, int? ExpectedDurationMinutes = null, string? DepositTrackingCode = null, string? DepositReceiptBase64 = null, string? DepositReceiptContentType = null);
public sealed record ReviewInput(int Rating, string? Comment);
