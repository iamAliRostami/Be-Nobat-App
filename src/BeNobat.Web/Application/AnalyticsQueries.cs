using BeNobat.Web.Domain;
using Microsoft.EntityFrameworkCore;

namespace BeNobat.Web.Application;

public sealed record AppointmentAggregate(Guid BranchId, Guid BusinessId, Guid? ResourceId,
    string BranchName, string BusinessName, string? ResourceName,
    int TotalCount, int CompletedCount, decimal Revenue, double Minutes);

public static class AnalyticsQueries
{
    // Keep the caller's authorization and date filters; return one row per branch/provider.
    public static IQueryable<AppointmentAggregate> Summarize(IQueryable<Appointment> query) =>
        query.AsNoTracking().GroupBy(a => new
        {
            a.BranchId, a.Branch.BusinessId, a.ResourceId,
            BranchName = a.Branch.Name, BusinessName = a.Branch.Business.Name,
            ResourceName = a.Resource == null ? null : a.Resource.Name
        }).Select(g => new AppointmentAggregate(
            g.Key.BranchId, g.Key.BusinessId, g.Key.ResourceId,
            g.Key.BranchName, g.Key.BusinessName, g.Key.ResourceName,
            g.Count(), g.Count(a => a.Status == AppointmentStatus.Completed),
            g.Sum(a => a.Status == AppointmentStatus.Completed ? a.FinalPrice : 0m),
            g.Sum(a => a.Status == AppointmentStatus.Completed
                ? Math.Max(0, (a.EndsAt - a.StartsAt).TotalMinutes) : 0)));
}
