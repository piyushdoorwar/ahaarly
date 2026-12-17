namespace Ahaarly.Api.Operations;

/// <summary>BE-31: caches the anonymous health probe result for a few seconds.</summary>
internal sealed class HealthProbeCache
{
    private static readonly TimeSpan Ttl = TimeSpan.FromSeconds(5);
    private readonly SemaphoreSlim Gate = new(1, 1);
    private long _expiresTicks;
    private bool _last;

    public async Task<bool> GetAsync(Func<Task<bool>> probe)
    {
        if (Environment.TickCount64 < Interlocked.Read(ref _expiresTicks))
            return _last;
        await Gate.WaitAsync();
        try
        {
            if (Environment.TickCount64 < Interlocked.Read(ref _expiresTicks))
                return _last;
            _last = await probe();
            Interlocked.Exchange(ref _expiresTicks, Environment.TickCount64 + (long)Ttl.TotalMilliseconds);
            return _last;
        }
        finally
        {
            Gate.Release();
        }
    }
}
