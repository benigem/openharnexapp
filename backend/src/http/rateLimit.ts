export class SlidingWindowRateLimiter {
  private readonly windowMs: number;
  private readonly maxRequests: number;
  private readonly buckets = new Map<string, number[]>();

  constructor(windowMs: number, maxRequests: number) {
    this.windowMs = windowMs;
    this.maxRequests = maxRequests;
  }

  check(key: string): { allowed: boolean; remaining: number; resetMs: number } {
    const now = Date.now();
    const cutoff = now - this.windowMs;
    const timestamps = (this.buckets.get(key) ?? []).filter((t) => t > cutoff);

    if (timestamps.length >= this.maxRequests) {
      const oldest = timestamps[0] ?? now;
      this.buckets.set(key, timestamps);
      return {
        allowed: false,
        remaining: 0,
        resetMs: Math.max(0, oldest + this.windowMs - now),
      };
    }

    timestamps.push(now);
    this.buckets.set(key, timestamps);
    if (this.buckets.size > 10_000) {
      this.prune(cutoff);
    }
    return {
      allowed: true,
      remaining: Math.max(0, this.maxRequests - timestamps.length),
      resetMs: this.windowMs,
    };
  }

  private prune(cutoff: number): void {
    for (const [key, list] of this.buckets.entries()) {
      const active = list.filter((t) => t > cutoff);
      if (active.length === 0) {
        this.buckets.delete(key);
      } else {
        this.buckets.set(key, active);
      }
    }
  }
}
