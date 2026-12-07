using BeNobat.Web.Infrastructure;
using Microsoft.EntityFrameworkCore;

namespace BeNobat.Web.Application;

public sealed record UnreadPriorityCount(string Priority, int Count);

public static class BroadcastQueries
{
    public static IQueryable<UnreadPriorityCount> UnreadCounts(AppDbContext db, Guid userId) =>
        db.AdminBroadcastMessages.AsNoTracking()
            .Where(m => (m.TargetUserId == null || m.TargetUserId == userId)
                && !db.AdminMessageReads.Any(r => r.UserId == userId && r.MessageId == m.Id))
            .GroupBy(m => m.Priority)
            .Select(g => new UnreadPriorityCount(g.Key, g.Count()));
}
