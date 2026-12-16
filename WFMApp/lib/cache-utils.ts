/**
 * A simple in-memory cache utility for API responses.
 * Stores data with a specified TTL (default 10 minutes).
 */

interface CacheEntry {
    data: any;
    expiry: number;
}

const cache = new Map<string, CacheEntry>();

const DEFAULT_TTL_MS = 10 * 60 * 1000; // 10 minutes

/**
 * Fetches data using the provided fetcher function, or returns cached data if available and valid.
 * @param key Unique key for the cache entry (usually the API URL/endpoint)
 * @param fetcher Async function that fetches the fresh data
 * @param ttlMs Time-to-live in milliseconds (default: 10 mins)
 */
export async function fetchWithCache<T>(
    key: string,
    fetcher: () => Promise<T>,
    ttlMs: number = DEFAULT_TTL_MS
): Promise<T> {
    const now = Date.now();
    const cached = cache.get(key);

    if (cached && cached.expiry > now) {
        console.debug(`[Cache Hit] Returning cached data for key: ${key}`);
        return cached.data as T;
    }

    // Cache miss or expired, fetch fresh data
    console.debug(`[Cache Miss] Fetching fresh data for key: ${key}`);
    const data = await fetcher();

    // Store in cache
    cache.set(key, {
        data,
        expiry: now + ttlMs
    });

    return data;
}

/**
 * Manually invalidates a specific cache key.
 */
export function invalidateCache(key: string): void {
    cache.delete(key);
}

/**
 * Clears the entire cache.
 */
export function clearCache(): void {
    cache.clear();
}
