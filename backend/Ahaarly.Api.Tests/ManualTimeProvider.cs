namespace Ahaarly.Api.Tests;

internal sealed class ManualTimeProvider(DateTimeOffset initial) : TimeProvider
{
    private long utcTicks = initial.UtcTicks;

    public override DateTimeOffset GetUtcNow() => new(Interlocked.Read(ref utcTicks), TimeSpan.Zero);

    internal void Advance(TimeSpan delta) => Interlocked.Add(ref utcTicks, delta.Ticks);
}
