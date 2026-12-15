using Ahaarly.Api.Admin;

namespace Ahaarly.Api.Tests;

public sealed class AdminActionReceiptTests
{
    [Fact]
    public async Task WS_08_receipt_is_actor_destination_bound_expiring_and_atomically_single_use()
    {
        var clock = new ManualTimeProvider(DateTimeOffset.UnixEpoch);
        var store = new AdminActionReceipts(clock);
        const string actor = "operator@example.com";
        const string path = "/admin/review?q=rice&source=admin";
        var id = store.Issue(actor, path, "draft-approved");
        Assert.Null(store.Consume(id, "other@example.com", path));
        Assert.Null(store.Consume(id, actor, "/admin/review"));
        Assert.Null(store.Consume("draft-approved", actor, path));
        var results = await Task.WhenAll(Enumerable.Range(0, 16).Select(_ =>
            Task.Run(() => store.Consume(id, actor, path))));
        Assert.Equal("draft-approved", Assert.Single(results.OfType<string>()));
        Assert.Null(store.Consume(id, actor, path));
        var expired = store.Issue(actor, path, "draft-deleted");
        clock.Advance(TimeSpan.FromMinutes(5));
        Assert.Null(store.Consume(expired, actor, path));
    }
}
