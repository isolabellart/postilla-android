# OkHttp connection cleanup on the Android main thread

## Observed failure

During Activity destruction, a lifecycle cleanup callback can trigger
`OkHttp ConnectionPool.evictAll()` on the Android main thread. Closing pooled
TLS sockets may perform network I/O, which can raise
`NetworkOnMainThreadException` and crash the application.

## Expected behavior

Activity lifecycle callbacks must not perform blocking network operations.
Connection cleanup must not block the UI thread.

## Follow-up

- Trace the Activity lifecycle cleanup path that invokes connection-pool eviction.
- Confirm whether eviction belongs at Activity scope or whether the OkHttp client
  and connection pool should be shared at application scope.
- Move any required blocking cleanup off the main thread.
- Preserve request cancellation, relay connectivity, and background notification
  behavior.

## Acceptance criteria

- No synchronous network I/O occurs from Activity destruction callbacks.
- Connection cleanup cannot raise `NetworkOnMainThreadException` on the main thread.
- Activity recreation and normal application shutdown remain stable.
