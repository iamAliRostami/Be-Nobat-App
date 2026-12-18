using System.ComponentModel.DataAnnotations;
using BeNobat.Web.Domain;
using BeNobat.Web.Application;
using BeNobat.Web.Infrastructure;
using BeNobat.Web.Security;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Identity;
using Microsoft.EntityFrameworkCore;

namespace BeNobat.Web.Api;

public static class AuthenticationEndpoints
{
    public static RouteGroupBuilder MapMobileAuthentication(this RouteGroupBuilder root)
    {
        var auth = root.MapGroup("/auth");
        auth.MapPost("/login", async (LoginInput input, UserManager<AppUser> users, SignInManager<AppUser> signIn, MobileTokenService tokens) =>
        {
            var raw = input.Identifier ?? input.Email ?? input.PhoneNumber;
            if (string.IsNullOrWhiteSpace(raw) || string.IsNullOrEmpty(input.Password) || input.Password.Length > 256)
                return ApiResults.Error("invalid_input", "A valid email or Iranian mobile number and password are required.");

            AppUser? user = null;
            if (UserInputValidation.TryNormalizeIranianMobile(raw, out var phone))
            {
                user = await users.Users.FirstOrDefaultAsync(u => u.PhoneNumber == phone || u.UserName == phone);
            }
            else if (Email(raw))
            {
                user = await users.FindByEmailAsync(raw.Trim()) ?? await users.Users.FirstOrDefaultAsync(u => u.UserName == raw.Trim());
            }
            else
            {
                return ApiResults.Error("invalid_input", "A valid email or Iranian mobile number and password are required.");
            }

            if (user is null) return ApiResults.Error("invalid_credentials", "Email or password is incorrect.", 401);
            if (user.LockoutEnabled && user.LockoutEnd > DateTimeOffset.UtcNow) return ApiResults.Error("account_locked", "This account is temporarily unavailable.", 401);
            if (string.IsNullOrEmpty(user.PasswordHash))
                return ApiResults.Error("password_not_set", "برای این شماره هنوز رمز عبوری ثبت نشده است. لطفاً از بخش «ثبت‌نام» با همین شماره رمز عبور خود را تعیین کنید.", 401);
            var result = await signIn.CheckPasswordSignInAsync(user, input.Password, lockoutOnFailure: true);
            if (!result.Succeeded) return ApiResults.Error(result.IsLockedOut ? "account_locked" : "invalid_credentials", "Email or password is incorrect.", 401);
            return Results.Ok(await tokens.IssueAsync(user));
        }).AllowAnonymous().RequireRateLimiting("mobile-auth");
        auth.MapPost("/forgot-password", async (ForgotPasswordInput input, UserManager<AppUser> users, AppDbContext db, CancellationToken ct) =>
        {
            var raw = input.Identifier?.Trim() ?? "";
            if (string.IsNullOrWhiteSpace(raw))
                return ApiResults.Error("invalid_input", "لطفاً ایمیل یا شماره موبایل خود را وارد کنید.");

            AppUser? user = null;
            string contactInfo = raw;
            if (UserInputValidation.TryNormalizeIranianMobile(raw, out var phone))
            {
                contactInfo = phone;
                user = await users.Users.FirstOrDefaultAsync(u => u.PhoneNumber == phone || u.UserName == phone, ct);
            }
            else if (Email(raw))
            {
                user = await users.FindByEmailAsync(raw) ?? await users.Users.FirstOrDefaultAsync(u => u.UserName == raw, ct);
            }
            else
            {
                user = await users.FindByNameAsync(raw);
            }

            if (user is not null)
            {
                var request = new PasswordResetRequest
                {
                    UserId = user.Id,
                    Identifier = raw,
                    ContactInfo = contactInfo,
                    Status = PasswordResetRequestStatus.Pending,
                    CreatedAt = DateTimeOffset.UtcNow,
                };
                db.PasswordResetRequests.Add(request);
                await db.SaveChangesAsync(ct);
            }

            return Results.Ok(new { message = "درخواست بازنشانی رمز عبور با موفقیت ثبت شد و توسط مدیر سامانه بررسی خواهد شد." });
        }).AllowAnonymous().RequireRateLimiting("mobile-auth");
        auth.MapPost("/register", async (RegisterInput input, UserManager<AppUser> users, MobileTokenService tokens, AppDbContext db) =>
        {
            if (!UserInputValidation.TryNormalizeDisplayName(input.DisplayName, out var displayName) ||
                string.IsNullOrEmpty(input.Password) || input.Password.Length > 256 || !UserInputValidation.TryNormalizeIranianMobile(input.PhoneNumber, out var phone))
                return ApiResults.Error("invalid_input", "A name, valid Iranian mobile number and password are required.");

            Branch? invitedBranch = null;
            if (!string.IsNullOrWhiteSpace(input.InviteCode))
            {
                var cleanCode = input.InviteCode.Trim().ToUpperInvariant();
                invitedBranch = await db.Branches.FirstOrDefaultAsync(b => b.InviteCode == cleanCode && b.DeletedAt == null && b.IsApproved);
                if (invitedBranch is null)
                {
                    return ApiResults.Error("invalid_invite_code", "کد دعوت شعبه وارد شده معتبر نمی‌باشد.", 400);
                }
            }

            string? email = null;
            if (!string.IsNullOrWhiteSpace(input.Email))
            {
                if (!Email(input.Email))
                    return ApiResults.Error("invalid_input", "The provided email address is invalid.");
                email = input.Email.Trim();
                if (await users.FindByEmailAsync(email) is not null)
                    return ApiResults.Error("duplicate_email", "This email is already registered.", 409);
            }

            var existingByPhone = await users.Users.FirstOrDefaultAsync(u => u.PhoneNumber == phone || u.UserName == phone);
            if (existingByPhone is not null)
            {
                if (!string.IsNullOrEmpty(existingByPhone.PasswordHash))
                    return ApiResults.Error("duplicate_phone", "This mobile number is already registered.", 409);

                // حساب مشتری حضوری بدون رمز عبور: با ثبت‌نام، رمز عبور روی همین حساب تنظیم می‌شود و تاریخچه نوبت‌ها حفظ می‌گردد.
                var addPassRes = await users.AddPasswordAsync(existingByPhone, input.Password);
                if (!addPassRes.Succeeded)
                {
                    if (addPassRes.Errors.Any(e => e.Code.StartsWith("Password", StringComparison.OrdinalIgnoreCase)))
                        return ApiResults.Error("weak_password", string.Join(" ", addPassRes.Errors.Select(e => e.Description)));
                    return IdentityError(addPassRes);
                }

                existingByPhone.DisplayName = displayName;
                existingByPhone.PhoneNumber = phone;
                existingByPhone.UserName = phone;
                if (email is not null) existingByPhone.Email = email;
                await users.UpdateAsync(existingByPhone);
                await users.SetLockoutEndDateAsync(existingByPhone, null);
                await users.ResetAccessFailedCountAsync(existingByPhone);
                if (!await users.IsInRoleAsync(existingByPhone, AppRoles.Customer))
                    await users.AddToRoleAsync(existingByPhone, AppRoles.Customer);

                if (invitedBranch is not null)
                {
                    db.BranchMemberships.Add(new BranchMembership
                    {
                        BranchId = invitedBranch.Id,
                        UserId = existingByPhone.Id,
                        Role = AppRoles.Staff
                    });
                    await db.SaveChangesAsync();
                    await TeamRoleSync.SyncAsync(users, db, existingByPhone);
                }

                return Results.Created("/api/v1/me", await tokens.IssueAsync(existingByPhone));
            }

            var user = new AppUser { Id = Guid.CreateVersion7(), UserName = phone, Email = email, DisplayName = displayName, PhoneNumber = phone, LockoutEnabled = true };
            var result = await users.CreateAsync(user, input.Password);
            if (!result.Succeeded)
            {
                if (result.Errors.Any(e => e.Code.StartsWith("Password", StringComparison.OrdinalIgnoreCase)))
                    return ApiResults.Error("weak_password", string.Join(" ", result.Errors.Select(e => e.Description)));
                return IdentityError(result);
            }
            var role = await users.AddToRoleAsync(user, AppRoles.Customer);
            if (!role.Succeeded) { await users.DeleteAsync(user); return IdentityError(role); }

            if (invitedBranch is not null)
            {
                db.BranchMemberships.Add(new BranchMembership
                {
                    BranchId = invitedBranch.Id,
                    UserId = user.Id,
                    Role = AppRoles.Staff
                });
                await db.SaveChangesAsync();
                await TeamRoleSync.SyncAsync(users, db, user);
            }

            return Results.Created("/api/v1/me", await tokens.IssueAsync(user));
        }).AllowAnonymous().RequireRateLimiting("mobile-auth");
        auth.MapPost("/refresh", async (RefreshInput input, MobileTokenService tokens) =>
        {
            if (string.IsNullOrWhiteSpace(input.RefreshToken) || input.RefreshToken.Length > 8192)
                return ApiResults.Error("invalid_input", "A valid refresh token is required.");
            var session = await tokens.RefreshAsync(input.RefreshToken.Trim());
            if (session is null)
                return ApiResults.Error("invalid_refresh_token", "Session expired. Please sign in again.", 401);
            return Results.Ok(session);
        }).AllowAnonymous().RequireRateLimiting("mobile-auth");
        auth.MapPost("/logout", async (HttpContext http, UserManager<AppUser> users) =>
        {
            var user = await users.GetUserAsync(http.User);
            if (user is not null && http.User.FindFirst(MobileAuthentication.SessionClaim)?.Value is { } session)
            {
                await users.RemoveAuthenticationTokenAsync(user, MobileAuthentication.Scheme, session);
                await users.RemoveAuthenticationTokenAsync(user, MobileAuthentication.RefreshScheme, session);
            }
            return Results.NoContent();
        }).RequireAuthorization(new AuthorizeAttribute { AuthenticationSchemes = MobileAuthentication.Scheme });

        var me = root.MapGroup("/me").RequireAuthorization(new AuthorizeAttribute { AuthenticationSchemes = MobileAuthentication.Scheme });
        me.MapGet("", async (HttpContext http, UserManager<AppUser> users, MobileTokenService tokens) =>
            Results.Ok(await tokens.UserAsync((await users.GetUserAsync(http.User))!)));
        me.MapPatch("", async (ProfileInput input, HttpContext http, UserManager<AppUser> users, MobileTokenService tokens) =>
        {
            if (!UserInputValidation.TryNormalizeDisplayName(input.DisplayName, out var displayName) || !UserInputValidation.TryNormalizeIranianMobile(input.PhoneNumber, out var phone))
                return ApiResults.Error("invalid_input", "A name and valid Iranian mobile number are required.");
            var user = (await users.GetUserAsync(http.User))!;
            user.DisplayName = displayName; user.PhoneNumber = phone;
            var result = await users.UpdateAsync(user);
            return result.Succeeded ? Results.Ok(await tokens.UserAsync(user)) : IdentityError(result);
        });
        me.MapPost("/password", async (PasswordInput input, HttpContext http, AppDbContext db, UserManager<AppUser> users, MobileTokenService tokens, CancellationToken ct) =>
        {
            if (string.IsNullOrEmpty(input.CurrentPassword) || input.CurrentPassword.Length > 256 || string.IsNullOrEmpty(input.NewPassword) || input.NewPassword.Length > 256) return ApiResults.Error("invalid_input", "Both passwords are required.");
            MobileSession? session = null;
            var result = await AccountCredentialChanges.ChangePasswordAsync(db, users, http.User, input.CurrentPassword, input.NewPassword, ct,
                async (user, _) => { session = await tokens.IssueAsync(user); });
            return result.Success ? Results.Ok(session) : CredentialError(result.Failure!.Value);
        });
        me.MapPost("/email", async (EmailInput input, HttpContext http, AppDbContext db, UserManager<AppUser> users, MobileTokenService tokens, CancellationToken ct) =>
        {
            if (!Email(input.Email) || string.IsNullOrEmpty(input.CurrentPassword) || input.CurrentPassword.Length > 256) return ApiResults.Error("invalid_input", "A valid email and current password are required.");
            var user = (await users.GetUserAsync(http.User))!;
            if (!await users.CheckPasswordAsync(user, input.CurrentPassword)) return ApiResults.Error("password_mismatch", "Current password is incorrect.");
            MobileSession? session = null;
            var result = await AccountCredentialChanges.ChangeEmailAsync(db, users, http.User, input.Email, ct,
                async (freshUser, _) => { session = await tokens.IssueAsync(freshUser); });
            return result.Success ? Results.Ok(session) : CredentialError(result.Failure!.Value);
        });
        me.MapPost("/avatar", async (AvatarInput input, HttpContext http, UserManager<AppUser> users, MobileTokenService tokens) =>
        {
            if (input.DataBase64 is null || input.DataBase64.Length > (UserAvatar.MaxBytes * 4 / 3 + 8) || !UserAvatar.AllowedContentTypes.Contains(input.ContentType)) return ApiResults.Error("invalid_avatar", "Use a PNG, JPEG or WebP image under 2 MB.");
            byte[] bytes;
            try { bytes = Convert.FromBase64String(input.DataBase64); } catch (FormatException) { return ApiResults.Error("invalid_avatar", "The image is invalid."); }
            if (bytes.Length is 0 || bytes.Length > UserAvatar.MaxBytes || !ValidImage(bytes, input.ContentType!)) return ApiResults.Error("invalid_avatar", "The image is invalid or too large.");
            var user = (await users.GetUserAsync(http.User))!; user.AvatarContentType = input.ContentType; user.AvatarData = bytes;
            var result = await users.UpdateAsync(user);
            return result.Succeeded ? Results.Ok(await tokens.UserAsync(user)) : IdentityError(result);
        });
        me.MapDelete("/avatar", async (HttpContext http, UserManager<AppUser> users, MobileTokenService tokens) =>
        {
            var user = (await users.GetUserAsync(http.User))!; user.AvatarContentType = null; user.AvatarData = null;
            var result = await users.UpdateAsync(user);
            return result.Succeeded ? Results.Ok(await tokens.UserAsync(user)) : IdentityError(result);
        });
        return root;
    }
    private static bool Email(string? value) => value is { Length: > 0 and <= 256 } && new EmailAddressAttribute().IsValid(value.Trim());
    private static IResult IdentityError(IdentityResult result) => ApiResults.Error("invalid_input", "The account details could not be saved.", fields: result.Errors.Select(e => new { code = e.Code, message = e.Description }).ToArray());
    private static IResult CredentialError(CredentialChangeFailure failure) => failure switch
    {
        CredentialChangeFailure.SessionExpired => ApiResults.Error("unauthorized", "This session has expired. Sign in again.", 401),
        CredentialChangeFailure.DuplicateEmail => ApiResults.Error("duplicate_email", "This email is already registered.", 409),
        CredentialChangeFailure.PasswordMismatch => ApiResults.Error("password_mismatch", "Current password is incorrect."),
        CredentialChangeFailure.WeakPassword => ApiResults.Error("weak_password", "Use at least six characters, a lowercase letter and a digit."),
        CredentialChangeFailure.SaveFailed => ApiResults.Error("conflict", "The account changed. Refresh and try again.", 409),
        _ => ApiResults.Error("invalid_input", "The account details are invalid."),
    };
    public static bool ValidImage(byte[] bytes, string contentType) => UserAvatar.ValidImage(bytes, contentType);
}
public sealed record LoginInput(string? Email, string? Password, string? PhoneNumber = null, string? Identifier = null);
public sealed record RegisterInput(string? DisplayName, string? Email, string? PhoneNumber, string? Password, string? InviteCode = null);
public sealed record ProfileInput(string? DisplayName, string? PhoneNumber);
public sealed record PasswordInput(string? CurrentPassword, string? NewPassword);
public sealed record EmailInput(string? Email, string? CurrentPassword);
public sealed record AvatarInput(string? ContentType, string? DataBase64);
public sealed record ForgotPasswordInput(string? Identifier);
public sealed record RefreshInput(string? RefreshToken);
