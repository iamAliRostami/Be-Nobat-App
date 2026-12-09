using BeNobat.Web.Application;
using BeNobat.Web.Domain;
using BeNobat.Web.Infrastructure;
using Microsoft.EntityFrameworkCore;
using Xunit;

namespace BeNobat.Web.Tests;

public sealed class PerformanceProjectionTests
{
    private static AppDbContext Database() => new(new DbContextOptionsBuilder<AppDbContext>()
        .UseNpgsql("Host=localhost;Database=unused").Options);

    [Fact]
    public void Cards_aggregate_reviews_and_do_not_select_media_or_review_bodies()
    {
        using var db = Database();
        var sql = db.Businesses.AsNoTracking().OrderBy(b => b.Id).Take(12)
            .Select(BusinessCardData.Projection).ToQueryString();
        Assert.Contains("avg(", sql);
        Assert.Contains("count(", sql);
        Assert.Contains("'Published'", sql);
        Assert.Contains("LIMIT", sql);
        Assert.DoesNotContain("\"AvatarData\"", sql);
        Assert.DoesNotContain("\"Comment\"", sql);
        Assert.DoesNotContain("\"ManagerReply\"", sql);
        // Header bytes are only tested for existence, never transferred to the server.
        Assert.Contains("\"HeaderData\" IS NOT NULL", sql);
        Assert.DoesNotContain("\"HeaderData\",", sql);
    }

    [Fact]
    public void Cards_keep_rating_semantics_for_empty_and_unpublished_reviews()
    {
        var project = BusinessCardData.Projection.Compile();
        var business = new Business { Name = "Test", City = "Tehran" };
        var empty = project(business);
        Assert.Equal(0, empty.ReviewCount);
        Assert.Null(empty.AverageRating);
        Assert.Equal("Tehran", empty.Address);
        business.Reviews.Add(new Review { Rating = 2, Status = ReviewStatus.Published });
        business.Reviews.Add(new Review { Rating = 5, Status = ReviewStatus.Published });
        business.Reviews.Add(new Review { Rating = 1, Status = ReviewStatus.Pending });
        var rated = project(business);
        Assert.Equal(2, rated.ReviewCount);
        Assert.Equal(3.5, rated.AverageRating);
    }

    [Fact]
    public void Analytics_preserves_filters_without_loading_receipts_or_profile_media()
    {
        using var db = Database();
        var branchId = Guid.NewGuid();
        var sql = db.Appointments.Where(a => a.BranchId == branchId)
            .Select(AppointmentAnalyticsRow.Projection).ToQueryString();
        Assert.Contains(branchId.ToString(), sql);
        Assert.Contains("\"DeletedAt\" IS NULL", sql);
        Assert.Contains("\"FinalPrice\"", sql);
        Assert.DoesNotContain("\"DepositReceiptData\"", sql);
        Assert.DoesNotContain("\"AvatarData\"", sql);
        Assert.DoesNotContain("\"HeaderData\"", sql);
        Assert.DoesNotContain("\"CustomerNote\"", sql);
    }

    [Theory]
    [InlineData(0)]
    [InlineData(1)]
    [InlineData(2)]
    [InlineData(3)]
    [InlineData(4)]
    [InlineData(5)]
    [InlineData(6)]
    public void Excluding_other_dates_preserves_weekly_offdays_and_dated_overrides(int offset)
    {
        var date = new DateOnly(2026, 12, 5).AddDays(offset);
        var branch = Guid.NewGuid();
        var resource = Guid.NewGuid();
        var rules = new List<AvailabilityRule>
        {
            new() { BranchId = branch, DayOfWeek = DayOfWeek.Saturday,
                StartsAt = new(8, 0), EndsAt = new(18, 0), IsAvailable = true },
            new() { BranchId = branch, ResourceId = resource, DayOfWeek = DayOfWeek.Sunday,
                StartsAt = new(10, 0), EndsAt = new(16, 0), IsAvailable = true },
            new() { BranchId = branch, ResourceId = resource, EffectiveDate = new(2026, 12, 7),
                StartsAt = new(11, 0), EndsAt = new(15, 0), IsAvailable = true },
            new() { BranchId = branch, EffectiveDate = new(2026, 12, 7),
                StartsAt = new(12, 0), EndsAt = new(13, 0), IsAvailable = false },
        };
        var all = AvailabilityResolver.Resolve(rules, date, branch, resource, 9, 18);
        var filtered = AvailabilityResolver.Resolve(
            rules.Where(r => r.EffectiveDate == null || r.EffectiveDate == date),
            date, branch, resource, 9, 18);
        Assert.Equal(all.ToArray(), filtered.ToArray());
    }
}
