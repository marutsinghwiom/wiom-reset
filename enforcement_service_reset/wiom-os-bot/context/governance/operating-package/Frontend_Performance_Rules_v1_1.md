# CSP App — Frontend Performance Rules v1.1

**Date:** March 25, 2026
**For:** Frontend engineer + Devender (gateway/backend)
**Context:** Server-authoritative app. Server decides all truth. This doc ensures that architecture doesn't make the app slow.
**Target device:** Budget Android, 2-3GB RAM, 5-inch screen, Tier-3 India (2G-4G, spotty)

**Core principle:**

> Make decisions server-side. Make rendering fast client-side.

---

## §1. Core Pattern: Cache → Show → Refresh

```
First open ever:    Shimmer skeleton → server call → render → cache locally
Every open after:   Show cached data instantly → background fetch → update diff
Pull-to-refresh:    Show current cached → fetch fresh → patch changed fields
Offline:            Show cached + "ऑफ़लाइन" indicator
```

**CSP never sees a blank screen after first use.**

**Reading can be eventually consistent. Commands must be authoritative.** Cache is acceptable for display screens (summary, list, detail). Write actions (withdraw, return, report) must wait for server confirmation before updating state.

---

## §2. Freshness Classes

Not all reads have the same stale tolerance. Cache and refresh accordingly.

| Class | Data type | Stale tolerance | Refresh trigger |
|---|---|---|---|
| **Hot** | Wallet summary, assurance strip, task feed top | 15-30 seconds | On screen open + background refresh |
| **Warm** | Earnings/security lists, device list | 1-5 minutes | On screen open if stale. On pull-to-refresh. |
| **Cold** | Timelines, older history pages, settlement archive | 10+ minutes | On explicit expand/paginate only |

**Rule:** Hot data refreshes on every screen open. Warm data refreshes only if stale threshold exceeded. Cold data fetches on demand only.

---

## §3. Rendering Rules

### 3.1 Shimmer Only on First Load

| Scenario | What CSP sees |
|---|---|
| First-ever screen open (no cache) | Shimmer skeleton matching layout shape |
| Subsequent opens (cache exists) | Cached data immediately + background refresh |
| Pull-to-refresh | Current data stays visible + refresh spinner |
| Server error on refresh | Cached data stays + "अपडेट नहीं हो सका" |
| Offline | Cached data stays + "ऑफ़लाइन" indicator |

### 3.2 Partial Render — Not All-or-Nothing

If one section is slow, don't block the entire screen.

| Priority | What renders | When |
|---|---|---|
| **First** | State block (current state, CTA) | Immediately from cache |
| **Second** | Action block (allowed_actions) | Immediately from cache |
| **Third** | Cost/consequence block | From cache or background fetch |
| **Fourth** | Timeline, history, secondary blocks | On expand or lazy load |

Screen-level shimmer only on first uncached open. Section-level skeleton for delayed secondary blocks. Row-level spinner for single-card action. CTA-level loading for commands. **Never freeze the full screen for one write.**

### 3.3 Diff Update — Not Full Re-render

When fresh data arrives, compare with cached. Only update changed fields.

```kotlin
// WRONG: re-render entire screen (flicker)
fun onFreshData(fresh: WalletSummary) {
    render(fresh)
}

// RIGHT: patch only changes
fun onFreshData(fresh: WalletSummary) {
    if (fresh.availableBalance != cached.availableBalance) {
        animateBalanceChange(cached.availableBalance, fresh.availableBalance)
    }
    if (fresh.walletState != cached.walletState) {
        updateStateBanner(fresh.walletState)
    }
    cached = fresh
}
```

### 3.4 Optimistic Navigation — Not Optimistic Truth

When CSP taps a row → navigate instantly → show cached/skeleton → fetch detail in parallel. Don't wait for network before screen transition.

```kotlin
// WRONG: wait for detail before navigating
fun onDeviceTap(deviceId: String) {
    showLoading()
    val detail = api.getDeviceDetail(deviceId)  // 2-3s wait
    navigateToDetail(detail)
}

// RIGHT: navigate first, fetch in parallel
fun onDeviceTap(deviceId: String) {
    val cached = localCache.getDeviceDetail(deviceId)
    navigateToDetail(cached ?: shimmer)  // Instant
    backgroundFetch {
        val fresh = api.getDeviceDetail(deviceId)
        localCache.save(fresh)
        updateDetailScreen(fresh)
    }
}
```

---

## §4. Request Discipline

### 4.1 One Screen = One Primary Read

No waterfall fetching. Don't make the app join multiple calls before showing anything.

```
❌ BAD (waterfall):
  fetch screen data → then fetch actions → then fetch consequences → then fetch counts

✅ GOOD:
  one summary payload for list screen
  one detail payload for detail screen
```

App talks to gateway only. Gateway composes from services. App never calls multiple endpoints to assemble one screen.

### 4.2 Duplicate Request Suppression

If user opens screen + pulls to refresh + background preload fires → 3 identical requests.

**Rule:** Same endpoint + same params + same screen session = one in-flight request only. New callers subscribe to same result. Discard duplicate refreshes while one is running.

```kotlin
// Use a request dedup layer
private val inFlight = ConcurrentHashMap<String, Deferred<Response>>()

suspend fun fetchWithDedup(key: String, call: suspend () -> Response): Response {
    return inFlight.getOrPut(key) {
        coroutineScope { async { call() } }
    }.also { inFlight.remove(key) }.await()
}
```

### 4.3 Conditional Preload

Preload adjacent screens only when conditions are met:

| Condition | Preload? |
|---|---|
| Decent network (3G+) | ✅ Yes |
| 2G / very slow | ❌ No — primary screen only |
| Battery low (<15%) | ❌ No |
| Last preload still fresh (within stale tolerance) | ❌ No — use cached |

| Screen open | Preload in background (if conditions met) |
|---|---|
| Wallet Home | Earnings + Security |
| Device List | First 3 device details |
| Home (future) | Assurance strip chips |

**Preload is low-priority.** Never compete with primary screen's fetch.

---

## §5. Cache Discipline

### 5.1 Local Read Cache Per Screen

Every gateway response cached locally (Room DB). On screen open, render from cache FIRST.

```kotlin
fun openScreen() {
    val cached = localCache.get(screenKey)
    if (cached != null) {
        render(cached)
        showStaleIndicator(cached.lastUpdatedAt)
    } else {
        showShimmer()
    }
    backgroundFetch { ... }
}
```

**Cache is NOT source of truth.** Server response always overwrites.

### 5.2 Cache Invalidation Triggers

| Trigger | What gets invalidated |
|---|---|
| Logout | All cached data |
| Role change | All cached data |
| App schema/version bump | All cached data |
| Successful write (withdrawal) | Wallet summary + earnings history |
| Successful write (device return) | Device list + affected device detail + wallet security |
| Successful write (cross-ledger transfer) | Wallet summary + wallet security + device detail |
| Successful write (condition report) | Device list + affected device detail |
| Successful write (device request) | Device list + orders |

**Without invalidation rules:** fast but wrong. CSP returns a device → device list still shows old state from cache. That breaks trust.

**Rule:** After any successful write, invalidate the caches it affects. Don't invalidate everything — just the affected module + cross-module dependencies.

### 5.3 Memory Budget

| Rule | Detail |
|---|---|
| Cache only current + adjacent screens | Don't cache entire app in memory |
| Max cached screens: 3 | Current + 2 preloaded. Beyond = fetch on demand. |
| Release background data on low memory | `onTrimMemory()` → clear preloaded first |
| App total memory target | <100MB |
| Per-module memory target | <30MB |

---

## §6. Pagination + List Rules

| Rule | Detail |
|---|---|
| Default page size | 20 items |
| Never refetch page 1-N if unchanged | Cache pages. Only fetch next page. |
| Preserve scroll position across refresh | Background refresh must not jump scroll. |
| Append older pages lazily | "और देखें" → loads next page |
| Cache only recent N pages per module | Oldest pages evicted first |
| Timelines default collapsed | Fetch older entries only on expand |

### List rendering

| Rule | Detail |
|---|---|
| Use LazyColumn (Compose) | Recycles off-screen items |
| Stable row keys | `device_id`, `item_id` — not list index |
| Memoize list rows | Don't rebuild row if data unchanged |
| Patch single row on state change | Don't rebuild entire list |

---

## §7. Offline Write Policy

Not all actions can be queued offline. Make this explicit.

| Action | Can queue offline? | Reason |
|---|---|---|
| **Withdrawal** | ✅ Yes | Designed for offline queueing. Same idempotency key on replay. 50% opacity + "भेजा जा रहा है..." |
| **Device return** | ❌ No | State transition must be confirmed. Block with "इंटरनेट ज़रूरी है" |
| **Condition report** | ❌ No | Auditable event. Must be server-confirmed. Block. |
| **Device request** | ❌ No | Requires cap check. Block. |
| **Accept customer return** | ❌ No | State transition. Block. |
| **Add money (wallet deduction)** | ❌ No | Atomic cross-ledger. Block. |

**When offline and action not queueable:** Block CTA with clear message. Do NOT fake pending state. Do NOT queue silently. CSP must know the action didn't happen.

---

## §8. Timeout + Retry

| Scenario | Behavior | Timeout |
|---|---|---|
| Normal fetch | Single attempt | 10 seconds |
| Slow network (2G) | Retry once | 15 seconds first, 10 seconds retry |
| No network | Show cached + "ऑफ़लाइन" | No fetch attempted |
| Server error (5xx) | Show cached + "अपडेट नहीं हो सका" | Retry on next pull-to-refresh |
| Auth error (401) | Redirect to login | No retry |

**Never retry more than once automatically.** Pull-to-refresh is CSP's manual retry.

---

## §9. Low-End Device Rules

Budget Android (2-3GB RAM, entry-level SoC):

| Rule | Detail |
|---|---|
| No nested scrolls | Single scrollable surface per screen |
| No heavy animations on list refresh | Diff-update, not full list rebuild |
| Parsing/diffing off UI thread | JSON → model transform on `Dispatchers.Default`, not Main |
| Max visible adornments per row | 1 badge + 1 status line + 1 CTA. No rich cards. |
| Avoid large JSON transforms on main thread | Parse in background, post result to UI |
| Recycle aggressively | LazyColumn handles this — don't fight it |

---

## §10. Backend / Gateway Payload Rules

**Performance is not only frontend discipline.** Gateway must deliver app-ready payloads.

### Payload design rules (for Devender)

| Rule | Detail |
|---|---|
| **Pre-composed payloads** | Gateway returns app-ready JSON. Frontend never joins ACS + PS + CS + Rate Card. Gateway does that. |
| **Summary endpoints lean** | List screens get minimal fields. Detail on demand. |
| **Detail endpoints complete** | One call = everything for that screen. No follow-up fetches needed. |
| **Include `last_updated_at`** | Every response. Frontend uses for stale indicator. |
| **Include `allowed_actions`** | In every item. Frontend never derives actions. |
| **Stable item IDs** | `device_id`, `item_id`, `cycle_id` — frontend uses for diffing. |
| **Enable gzip compression** | Typical summary <500 bytes compressed. |
| **Precompute display values** | Carry fee ₹, accumulated, cap status — computed by gateway, not frontend. |

### Payload size targets

| Endpoint type | Max payload | Example |
|---|---|---|
| Summary (Hot) | <2KB | Wallet summary, device list summary |
| List page (Warm) | <10KB | 20 earnings items, 10 devices |
| Detail (on demand) | <5KB | One device detail with timeline |
| Action result | <1KB | Withdrawal request confirmation |

### Endpoint shape pattern (every module)

| Endpoint type | Purpose | Fetch pattern |
|---|---|---|
| **Module summary** | Fast. Summary only. 95% of scans stop here. | On every screen open |
| **Module list** | Paginated. Summary per item. | On tab open or scroll |
| **Item detail** | Rich. Full history. | On tap only |
| **Command** | Explicit. Idempotent. Returns minimal updated state. | On user action only |

---

## §11. Anti-Patterns (Never Do This)

| Anti-pattern | Why it's wrong | What to do instead |
|---|---|---|
| Show optimistic state for writes | CSP sees wrong state if server rejects | Wait for server confirmation. Show CTA-level loading. |
| Derive actions locally from state | Breaks "server decides" contract | Render `allowed_actions` from server only |
| Cache forever without invalidation | Fast but wrong — stale data | Invalidation triggers per §5.2 |
| Join multiple APIs client-side | App becomes slow orchestrator | One gateway call per screen |
| Full list rebuild on single item change | Jank, dropped frames | Stable keys + diff + patch single row |
| Background retry loops | Battery drain | Single retry max. Pull-to-refresh for manual retry. |
| Preload on weak network | Competes with primary screen | Conditional preload per §4.3 |

---

## §12. Performance Targets

| Metric | Target | How to measure |
|---|---|---|
| First screen render (cached) | <200ms | Time from screen open to first paint |
| First screen render (no cache) | <3 seconds on 3G | Time from screen open to data visible |
| Background refresh | <5 seconds on 3G | Time from fetch start to cache updated |
| Pull-to-refresh | <3 seconds on 3G | Time from pull to "अभी अपडेट हुआ" |
| List scroll | 60fps, no dropped frames | Android Studio profiler |
| App cold start | <2 seconds | Tap to Home screen visible |
| App memory | <100MB total, <30MB per module | Android Studio profiler |
| Payload size (summary) | <2KB compressed | Network inspector |
| Payload size (list page) | <10KB compressed | Network inspector |

---

## §13. Per-Module Cache Strategy

### Wallet

| Screen | Cache | Freshness | Preload |
|---|---|---|---|
| Summary | Room. Show on open. | Hot (30s) | Earnings + Security (conditional) |
| Earnings | Last 2 cycles cached. Older paginated. | Warm (5 min) | Nothing |
| Security | Full list cached (typically <20 items). | Warm (5 min) | Nothing |
| Withdrawal flow | No cache — action flow. | N/A — always fresh | Fetch summary for latest balance |
| Add Money flow | No cache — action flow. | N/A | Nothing |

### NetBox

| Screen | Cache | Freshness | Preload |
|---|---|---|---|
| Device List | All devices cached (3-10 typical). | Hot (30s) | First 3 device details (conditional) |
| Device Detail | Cached on first view. | Warm (5 min) | Nothing |
| Return/Report/Request | No cache — action flows. | N/A | Nothing |

### Home (future)

| Screen | Cache | Freshness | Preload |
|---|---|---|---|
| Assurance Strip | 4 chip values cached. | Hot (15s) | Nothing — strip IS the preload |
| Task Feed | Top 20 tasks cached. | Hot (30s) | First task drilldown (conditional) |

---

## What Does NOT Change

| Architecture rule | Still true |
|---|---|
| Server decides all truth | ✅ Cache is display optimization |
| Server decides CTA state | ✅ Cached CTA refreshed in background |
| Server decides allowed_actions | ✅ From cache, updated on refresh |
| App never computes business logic | ✅ Cache stores server response as-is |
| Server orders lists | ✅ Cached list in server order |
| App never derives actions from state | ✅ Only renders allowed_actions |

> **Cache = "show what server told me last time while I ask again."**

---

*CSP App Frontend Performance Rules v1.1 | March 25, 2026 | Consultant reviewed*
