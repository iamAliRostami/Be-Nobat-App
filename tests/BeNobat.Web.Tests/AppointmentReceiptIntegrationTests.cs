using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using BeNobat.Web.Api;
using BeNobat.Web.Application;
using BeNobat.Web.Domain;
using BeNobat.Web.Infrastructure;
using BeNobat.Web.Security;
using Microsoft.AspNetCore.Authentication;
using Microsoft.AspNetCore.Authentication.Cookies;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.DataProtection;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Identity;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Options;
using Xunit;

namespace BeNobat.Web.Tests;

public sealed class AppointmentReceiptIntegrationTests
{
    private static readonly byte[] Receipt = Convert.FromBase64String(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aL5sAAAAASUVORK5CYII=");

    [Fact]
    public async Task Booking_validates_receipt_and_only_authorized_actors_can_retrieve_the_stored_bytes()
    {
        var connection = Environment.GetEnvironmentVariable("BENOBAT_TEST_DB");
        if (string.IsNullOrWhiteSpace(connection))
            Assert.Skip("Set BENOBAT_TEST_DB to an initialized disposable PostgreSQL database.");

        var ct = TestContext.Current.CancellationToken;
        var builder = WebApplication.CreateSlimBuilder();
        builder.WebHost.UseUrls("http://127.0.0.1:0");
        builder.Services.AddDbContextFactory<AppDbContext>(options => options.UseNpgsql(connection));
        builder.Services.AddIdentity<AppUser, IdentityRole<Guid>>().AddEntityFrameworkStores<AppDbContext>();
        builder.Services.AddSingleton<IDataProtectionProvider, EphemeralDataProtectionProvider>();
        builder.Services.AddAuthentication()
            .AddScheme<AuthenticationSchemeOptions, MobileBearerHandler>(MobileAuthentication.Scheme, _ => { });
        builder.Services.AddAuthorization();
        builder.Services.AddHttpContextAccessor();
        builder.Services.AddScoped<ApiScope>();
        builder.Services.AddScoped<AppointmentBookingService>();
        builder.Services.AddScoped<MobileTokenService>();
        await using var app = builder.Build();
        app.UseAuthentication();
        app.UseAuthorization();
        app.MapGroup("/api/v1").MapCustomerEndpoints();
        app.MapAppointmentReceiptMedia();
        await app.StartAsync(ct);

        await using var scope = app.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<AppDbContext>();
        var tokens = scope.ServiceProvider.GetRequiredService<MobileTokenService>();
        var principals = scope.ServiceProvider.GetRequiredService<IUserClaimsPrincipalFactory<AppUser>>();
        var cookies = scope.ServiceProvider.GetRequiredService<IOptionsMonitor<CookieAuthenticationOptions>>()
            .Get(IdentityConstants.ApplicationScheme);
        var customer = NewUser();
        var manager = NewUser();
        var unrelated = NewUser();
        var staff = NewUser();
        var business = new Business { Name = "Receipt test", Slug = "receipt-" + Guid.NewGuid().ToString("N") };
        var branch = new Branch { Name = "Receipt branch", BusinessId = business.Id, TimeZoneId = "Etc/UTC", DepositPercentage = 25 };
        var otherBranch = new Branch { Name = "Other receipt branch", BusinessId = business.Id, TimeZoneId = "Etc/UTC" };
        var service = new Service { Name = "Receipt test service", BusinessId = business.Id, DurationMinutes = 30, Price = 1000 };
        var resource = new Resource { Name = "Receipt provider", BranchId = branch.Id, UserId = staff.Id };
        var managerMembership = new BranchMembership { BranchId = branch.Id, UserId = manager.Id, Role = AppRoles.Manager };
        db.AddRange(customer, manager, unrelated, staff, business, branch, otherBranch, service, resource,
            new BranchService { BranchId = branch.Id, ServiceId = service.Id, Price = 1000 },
            new ServiceResource { ResourceId = resource.Id, ServiceId = service.Id },
            managerMembership,
            new BranchMembership { BranchId = otherBranch.Id, UserId = unrelated.Id, Role = AppRoles.Manager },
            new BranchMembership { BranchId = branch.Id, UserId = staff.Id, Role = AppRoles.Staff });
        await db.SaveChangesAsync(ct);

        using var handler = new HttpClientHandler { AllowAutoRedirect = false, UseCookies = false };
        using var http = new HttpClient(handler) { BaseAddress = new Uri(app.Urls.Single()) };
        var customerToken = (await tokens.IssueAsync(customer)).AccessToken;
        var managerToken = (await tokens.IssueAsync(manager)).AccessToken;
        var unrelatedToken = (await tokens.IssueAsync(unrelated)).AccessToken;
        var staffToken = (await tokens.IssueAsync(staff)).AccessToken;
        var start = BranchClock.FromLocal(BranchClock.Today("Etc/UTC").AddDays(7), new TimeOnly(9, 0), "Etc/UTC");
        var input = new BookingInput(business.Id, branch.Id, [service.Id], resource.Id, start, "09121234567", null, true,
            ExpectedPrice: 1000, ExpectedDurationMinutes: 30, DepositTrackingCode: "receipt-123");
        try
        {
            async Task ExpectFailure(BookingInput invalid, HttpStatusCode expectedStatus, string code)
            {
                using var response = await Send(http, HttpMethod.Post, "/api/v1/appointments", customerToken, invalid, ct);
                Assert.Equal(expectedStatus, response.StatusCode);
                Assert.Equal(code, (await response.Content.ReadFromJsonAsync<ApiError>(ct))?.Code);
            }

            var valid = input with { DepositReceiptBase64 = Convert.ToBase64String(Receipt), DepositReceiptContentType = "image/png" };
            await ExpectFailure(input, HttpStatusCode.BadRequest, "deposit_receipt_required");
            await ExpectFailure(valid with { DepositReceiptBase64 = "invalid base64!" }, HttpStatusCode.BadRequest, "invalid_deposit_receipt");
            await ExpectFailure(valid with { DepositReceiptContentType = "image/jpeg" }, HttpStatusCode.BadRequest, "invalid_deposit_receipt");
            await ExpectFailure(valid with { DepositReceiptContentType = "image/svg+xml" }, HttpStatusCode.BadRequest, "invalid_deposit_receipt");
            await ExpectFailure(valid with { DepositReceiptBase64 = Convert.ToBase64String(new byte[BookingReceipt.MaxBytes + 1]) },
                HttpStatusCode.RequestEntityTooLarge, "deposit_receipt_too_large");
            await ExpectFailure(valid with { DepositReceiptBase64 = Convert.ToBase64String(new byte[BookingReceipt.MaxBytes + 4]) },
                HttpStatusCode.RequestEntityTooLarge, "deposit_receipt_too_large");
            Assert.False(await db.Appointments.AnyAsync(a => a.BranchId == branch.Id, ct));

            using var created = await Send(http, HttpMethod.Post, "/api/v1/appointments", customerToken, valid, ct);
            Assert.Equal(HttpStatusCode.Created, created.StatusCode);
            var booked = Assert.IsType<AppointmentDto>(await created.Content.ReadFromJsonAsync<AppointmentDto>(ct));
            Assert.True(booked.DepositRequired);
            Assert.Equal(25, booked.DepositPercentage);
            Assert.Equal(250, booked.DepositAmount);
            Assert.Equal(input.DepositTrackingCode, booked.DepositTrackingCode);
            Assert.NotNull(booked.DepositPaidAt);
            Assert.True(booked.HasDepositReceipt);
            var receiptUrl = Assert.IsType<string>(booked.DepositReceiptUrl);
            Assert.Equal($"/api/v1/appointments/{booked.Id}/receipt", receiptUrl);

            using var detail = await Send(http, HttpMethod.Get, created.Headers.Location!.ToString(), customerToken, null, ct);
            detail.EnsureSuccessStatusCode();
            var fetched = Assert.IsType<AppointmentDto>(await detail.Content.ReadFromJsonAsync<AppointmentDto>(ct));
            Assert.Equal(booked.DepositPaidAt, fetched.DepositPaidAt);
            Assert.Equal(receiptUrl, fetched.DepositReceiptUrl);
            using var history = await Send(http, HttpMethod.Get, "/api/v1/appointments", customerToken, null, ct);
            history.EnsureSuccessStatusCode();
            var listed = Assert.Single((await history.Content.ReadFromJsonAsync<ApiPage<AppointmentDto>>(ct))!.Items);
            Assert.True(listed.HasDepositReceipt);
            Assert.Equal(250, listed.DepositAmount);

            foreach (var actor in new[] { customerToken, managerToken })
            {
                using var file = await Send(http, HttpMethod.Get, receiptUrl, actor, null, ct);
                await AssertReceipt(file, ct);
            }

            using var anonymous = await http.GetAsync(receiptUrl, ct);
            Assert.Equal(HttpStatusCode.Unauthorized, anonymous.StatusCode);
            foreach (var actor in new[] { unrelatedToken, staffToken })
            {
                using var denied = await Send(http, HttpMethod.Get, receiptUrl, actor, null, ct);
                Assert.Equal(HttpStatusCode.NotFound, denied.StatusCode);
            }

            var mediaUrl = $"/media/appointment/{booked.Id}/receipt";
            using var anonymousMedia = await http.GetAsync(mediaUrl, ct);
            Assert.True(anonymousMedia.StatusCode is HttpStatusCode.Redirect or HttpStatusCode.Unauthorized);
            async Task<HttpResponseMessage> FetchAsBrowser(AppUser user)
            {
                using var request = new HttpRequestMessage(HttpMethod.Get, mediaUrl);
                var principal = await principals.CreateAsync(user);
                var ticket = cookies.TicketDataFormat.Protect(new AuthenticationTicket(principal, IdentityConstants.ApplicationScheme));
                request.Headers.Add("Cookie", $"{cookies.Cookie.Name}={ticket}");
                return await http.SendAsync(request, ct);
            }

            using var browserFile = await FetchAsBrowser(manager);
            await AssertReceipt(browserFile, ct);
            using var foreignBrowser = await FetchAsBrowser(unrelated);
            Assert.Equal(HttpStatusCode.NotFound, foreignBrowser.StatusCode);

            managerMembership.DeletedAt = DateTimeOffset.UtcNow;
            await db.SaveChangesAsync(ct);
            using var revoked = await Send(http, HttpMethod.Get, receiptUrl, managerToken, null, ct);
            Assert.Equal(HttpStatusCode.NotFound, revoked.StatusCode);
            using var revokedBrowser = await FetchAsBrowser(manager);
            Assert.Equal(HttpStatusCode.NotFound, revokedBrowser.StatusCode);

            branch.DepositPercentage = 0;
            await db.SaveChangesAsync(ct);
            using var withoutDeposit = await Send(http, HttpMethod.Post, "/api/v1/appointments", customerToken,
                input with { StartsAt = start.AddHours(1), DepositTrackingCode = null }, ct);
            Assert.Equal(HttpStatusCode.Created, withoutDeposit.StatusCode);
            var ordinary = Assert.IsType<AppointmentDto>(await withoutDeposit.Content.ReadFromJsonAsync<AppointmentDto>(ct));
            Assert.False(ordinary.DepositRequired);
            Assert.False(ordinary.HasDepositReceipt);
            Assert.Null(ordinary.DepositReceiptUrl);
            using var absent = await Send(http, HttpMethod.Get, $"/api/v1/appointments/{ordinary.Id}/receipt", customerToken, null, ct);
            Assert.Equal(HttpStatusCode.NotFound, absent.StatusCode);
        }
        finally
        {
            await db.Appointments.IgnoreQueryFilters().Where(a => a.BranchId == branch.Id).ExecuteDeleteAsync(ct);
            await db.ServiceResources.IgnoreQueryFilters().Where(x => x.ResourceId == resource.Id).ExecuteDeleteAsync(ct);
            await db.BranchServices.IgnoreQueryFilters().Where(x => x.ServiceId == service.Id).ExecuteDeleteAsync(ct);
            await db.BranchMemberships.IgnoreQueryFilters().Where(x => x.BranchId == branch.Id || x.BranchId == otherBranch.Id).ExecuteDeleteAsync(ct);
            await db.Resources.IgnoreQueryFilters().Where(x => x.Id == resource.Id).ExecuteDeleteAsync(ct);
            await db.Services.IgnoreQueryFilters().Where(x => x.Id == service.Id).ExecuteDeleteAsync(ct);
            await db.Branches.IgnoreQueryFilters().Where(x => x.BusinessId == business.Id).ExecuteDeleteAsync(ct);
            await db.Businesses.IgnoreQueryFilters().Where(x => x.Id == business.Id).ExecuteDeleteAsync(ct);
            var users = new[] { customer.Id, manager.Id, unrelated.Id, staff.Id };
            await db.Users.Where(x => users.Contains(x.Id)).ExecuteDeleteAsync(ct);
        }
    }

    private static AppUser NewUser() => new()
    {
        Id = Guid.NewGuid(), UserName = "receipt-" + Guid.NewGuid().ToString("N"), DisplayName = "Receipt tester",
        SecurityStamp = Guid.NewGuid().ToString("N"),
    };

    private static async Task<HttpResponseMessage> Send(HttpClient http, HttpMethod method, string path,
        string token, BookingInput? input, CancellationToken ct)
    {
        using var request = new HttpRequestMessage(method, path);
        request.Headers.Authorization = new AuthenticationHeaderValue("Bearer", token);
        if (input is not null) request.Content = JsonContent.Create(input);
        return await http.SendAsync(request, ct);
    }

    private static async Task AssertReceipt(HttpResponseMessage response, CancellationToken ct)
    {
        Assert.Equal(HttpStatusCode.OK, response.StatusCode);
        Assert.Equal("image/png", response.Content.Headers.ContentType?.MediaType);
        Assert.True(response.Headers.CacheControl?.Private);
        Assert.True(response.Headers.CacheControl?.NoStore);
        Assert.Equal("nosniff", Assert.Single(response.Headers.GetValues("X-Content-Type-Options")));
        Assert.Equal(Receipt, await response.Content.ReadAsByteArrayAsync(ct));
    }
}
