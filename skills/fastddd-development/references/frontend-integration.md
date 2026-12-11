# Frontend integration patterns

> A Next.js or SPA client calling a FastDDD backend. Part of the `fastddd-development` skill.

## Frontend integration patterns

> **⚠️ Response-envelope prerequisite**: `fastddd.web.response-wrapper.enabled` defaults **off**. The backend produces the `{code,data,message}` envelope via **Controllers explicitly returning `ApiResponse.success(...)`** (the codegen templates do exactly that), not auto-wrapping. The frontend "auto-unwrapping `ApiResponse<T>`" holds only when the backend actually produces the envelope — a hand-written Controller that forgets the explicit wrap returns a bare DTO, and the frontend interceptor passes it through, leaving business fields undefined. To auto-wrap bare DTO returns too, set `fastddd.web.response-wrapper.enabled=true` explicitly. Mixing is safe: methods that already return `ApiResponse` / `ResponseEntity` / `Result` are passed through unchanged, and so are `byte[]` and `void` returns and the API documentation endpoints. A `String` return is wrapped into the envelope when the client accepts JSON, and stays plain text for `Accept: text/plain`. With `fastddd.jackson.enabled=true` every Long becomes a string, including the envelope's `timestamp`.

> **What the stock scaffold speaks**: the framework's login returns `accessToken` / `refreshToken` in the JSON body, the JWT filter reads the `Authorization` header only, and CSRF is disabled. The cookie + SSO flow below (`session_token`, `NEXT_PUBLIC_ACCOUNT_URL`, `credentials: 'include'`) is a project-level setup from projects that replaced the framework's filter chain — with an unmodified scaffold, send `Authorization: Bearer <accessToken>` instead.

### SSO middleware route protection

```typescript
// middleware.ts — checks cookie existence only, as UX redirection.
// JWT verification is done by the backend; the frontend middleware does not validate token validity.
import { NextResponse } from 'next/server';
import type { NextRequest } from 'next/server';

export function middleware(request: NextRequest) {
  const hasSessionCookie = request.cookies.has('session_token');
  if (!hasSessionCookie) {
    const loginUrl = new URL('/login', process.env.NEXT_PUBLIC_ACCOUNT_URL);
    loginUrl.searchParams.set('redirect_uri', request.url);
    return NextResponse.redirect(loginUrl);
  }
  return NextResponse.next();
}
export const config = { matcher: ['/app/:path*'] };
```

### API client design rules

- Send `Authorization: Bearer <accessToken>` for the unmodified scaffold. In a cookie-based SSO deployment, use `credentials: 'include'` when the approved cross-origin setup requires it.
- On 401 follow the project's authentication flow. Inspect the response envelope as well, since stock login can return an HTTP 200 with an application code of 401.
- Wrap network errors and JSON parse errors uniformly as `ApiClientError`
- Use `AbortController` for request timeouts (e.g. 15 seconds)
- Backend `ApiResponse<T>` auto-unwrapping: `{ code, message, data, success, failure }` → return `data` on success, throw on failure (a business error also carries `errCode`)

### Schema-driven forms

- Fetch the field schema from the backend API (`/api/<resource>/{code}/schema`); the frontend never hard-codes field definitions
- Hard-coding is fallback only (degraded when the network fails)
- Form steps, field types, validation rules, and conditional visibility are all schema-driven

### Auto-save pattern

- Hold the latest data in a `useRef` to avoid closures capturing stale values
- Use `AbortController` to cancel the previous unfinished save
- Auto-retry on failure (exponential backoff, at most 3 times)
- On component unmount set `mountedRef = false`; check it in `onSuccess`/`onError` before updating state

### Frontend security essentials

- Avoid persisting bearer tokens in browser storage. For the cookie-based SSO pattern, use HttpOnly cookies and verify CSRF protection for state-changing requests authenticated by those cookies.
- Previews of protected content are watermarked or obfuscated; downloads are triggered via JS, never exposing signed URLs
- User confirmations (e.g. disclaimers) use the checkbox + disabled-button pattern
