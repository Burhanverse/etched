# Downloads QA

Stdlib-only test server + adb matrix for the native Etched download manager.
Results live in `docs/downloads-bugs.md`.

## Run
```bash
python3 scripts/qa/downloads-server.py &          # host 127.0.0.1:8080
adb -s <serial> reverse tcp:18080 tcp:8080         # phone localhost:18080 -> host:8080 (phone :8080 may be occupied by an on-device service)
# in Etched: http://localhost:18080/
```

## Endpoints
| Path | Behavior |
|---|---|
| `/file/<MB>` | Ranges, strong ETag, Last-Modified, 206/416, If-Range |
| `/noranges/<MB>` | 200 only, ignores Range |
| `/unknown/<MB>` | Chunked, no Content-Length |
| `/weak/<MB>` | Weak ETag `W/"x"` only |
| `/gzip/<MB>` | `Content-Encoding: gzip` attachment |
| `/slow/<MB>?bps=N` | Throttled stream |
| `/drop/<MB>?after=N[&lie=1]` | Connection drops after N bytes (lie: wrong Content-Length) |
| `/changing/<MB>` | ETag changes per request |
| `/redirect/<n>`, `/redirect-loop` | Redirect chains / loops |
| `/cd/<case>` | star, quoted, traversal, long, unicode, empty, noext, wrongmime |
| `/login` → `/auth`, `/post-form` → `/post-download` | Cookie auth; form POST attachment |
| `/blob`, `/data` | Blob/data: download pages (incl. 200MB blob, revoked blob) |
| `/pdf?attach=0\|1` | PDF inline vs attachment |
| `/ratelimit`, `/500` | 429+Retry-After / 503, then success |
| `/apk`, `/xpi` | APK-typed tiny file; XPI extension MIME |
| `/state` | Hit counters JSON |

## Device state checks
```bash
adb -s <serial> shell dumpsys notification | grep -A3 etched
adb -s <serial> shell dumpsys jobscheduler | grep -i etched
adb -s <serial> shell dumpsys activity services com.etched.browser
adb -s <serial> shell content query --uri content://media/external/downloads --projection _display_name:_size:mime_type:is_pending
adb -s <serial> shell run-as com.etched.browser ls databases cache files
adb -s <serial> logcat --pid=$(adb -s <serial> shell pidof com.etched.browser)
```
