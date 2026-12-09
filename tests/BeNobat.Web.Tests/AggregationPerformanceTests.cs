using BeNobat.Web.Application;
using BeNobat.Web.Domain;
using BeNobat.Web.Infrastructure;
using Microsoft.EntityFrameworkCore;
using Xunit;

namespace BeNobat.Web.Tests;

public sealed class AggregationPerformanceTests
{
    private static AppDbContext Database() => new(new DbContextOptionsBuilder<AppDbContext>()
        .UseNpgsql("Host=localhost;Database=unused").Options);

    [Fact]
    public void Move_calendar_does_not_load_receipts_profiles_or_branch_media()
    {
        using var db = Database();
        var sql = db.Appointments.Select(MoveCalendarRow.Projection).ToQueryString();
        Assert.Contains("\"StartsAt\"", sql);
        Assert.Contains("\"DisplayName\"", sql);
        Assert.DoesNotContain("\"DepositReceiptData\"", sql);
        Assert.DoesNotContain("\"AvatarData\"", sql);
        Assert.DoesNotContain("\"HeaderData\"", sql);
        Assert.DoesNotContain("\"PasswordHash\"", sql);
    }

    [Fact]
    public void Analytics_aggregates_in_postgres_and_preserves_input_scope()
    {
        using var db = Database();
        var id = Guid.NewGuid();
        var sql = AnalyticsQueries.Summarize(db.Appointments.Where(a => a.BranchId == id)).ToQueryString();
        Assert.Contains(id.ToString(), sql);
        Assert.Contains("GROUP BY", sql);
        Assert.Contains("sum(", sql);
        Assert.Contains("count(", sql);
        Assert.Contains("'Completed'", sql);
        Assert.DoesNotContain("\"DepositReceiptData\"", sql);
        Assert.DoesNotContain("\"AvatarData\"", sql);
    }

    [Fact]
    public void Unread_badges_filter_recipient_and_reads_in_sql()
    {
        using var db = Database();
        var id = Guid.NewGuid();
        var sql = BroadcastQueries.UnreadCounts(db, id).ToQueryString();
        Assert.Contains(id.ToString(), sql);
        Assert.Contains("NOT EXISTS", sql);
        Assert.Contains("\"TargetUserId\" IS NULL", sql);
        Assert.Contains("\"UserId\"", sql);
        Assert.Contains("GROUP BY", sql);
        Assert.Contains("count(", sql);
        Assert.DoesNotContain("\"Body\"", sql);
    }

    [Fact]
    public void Analytics_totals_match_detail_rows_including_cancelled_and_unassigned()
    {
        var business = new Business { Name = "Business" };
        var branch = new Branch { Name = "Branch", Business = business, BusinessId = business.Id };
        var start = DateTimeOffset.UtcNow;
        var appointments = new[]
        {
            new Appointment { Branch = branch, BranchId = branch.Id, Status = AppointmentStatus.Completed,
                StartsAt = start, EndsAt = start.AddMinutes(45), FinalPrice = 120 },
            new Appointment { Branch = branch, BranchId = branch.Id, Status = AppointmentStatus.Cancelled,
                StartsAt = start, EndsAt = start.AddMinutes(30), FinalPrice = 500 },
            new Appointment { Branch = branch, BranchId = branch.Id, Status = AppointmentStatus.Completed,
                StartsAt = start, EndsAt = start.AddMinutes(-5), FinalPrice = 80 }
        };
        var result = Assert.Single(AnalyticsQueries.Summarize(appointments.AsQueryable()));
        Assert.Null(result.ResourceId);
        Assert.Equal(3, result.TotalCount);
        Assert.Equal(2, result.CompletedCount);
        Assert.Equal(200, result.Revenue);
        Assert.Equal(45, result.Minutes);
    }
}
