# Frontend integration patterns

> A Next.js or SPA client calling a FastDDD backend. Part of the `fastddd-development` skill.

## Frontend integration patterns

> **⚠️ Response-envelope prerequisite**: `fastddd.web.response-wrapper.enabled` defaults **off**. The backend produces the `{code,data,message}` envelope via **Controllers explicitly returning `ApiResponse.success(...)`** (the codegen templates do exactly that), not auto-wrapping. The frontend "auto-unwrapping `ApiResponse<T>`" holds only when the backend actually produces the envelope — a hand-written Controller that forgets the explicit wrap returns a bare DTO, and the frontend interceptor passes it through, leaving business fields undefined. To auto-wrap bare DTO returns too, set `fastddd.web.response-wrapper.enabled=true` explicitly. Mixing is safe: methods that already return `ApiResponse` / `ResponseEntity` / `Result` are passed through unchanged. One more effect of switching it on (framework 1.1.3): the project's API documentation pages stop listing the endpoints — Swagger UI shows its built-in `Swagger Petstore` example — until one more class is added; the `fastddd-init` skill's `references/api-documentation.md` gives it.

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

- Always send cookies with `credentials: 'include'`
- On 401 redirect to the SSO login page (never store tokens in localStorage/sessionStorage)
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

- Never store JWT tokens client-side (no localStorage/sessionStorage)
- Authentication relies entirely on HttpOnly cookies carried automatically by the browser
- Previews of protected content are watermarked or obfuscated; downloads are triggered via JS, never exposing signed URLs
- User confirmations (e.g. disclaimers) use the checkbox + disabled-button pattern
