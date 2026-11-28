# Framework API reference

> Essentials of the FastDDD framework API. Part of the `fastddd-development` skill.

### BusinessException constructors

```java
// com.gallop.fastddd.common.exception.BusinessException extends RuntimeException
// fields: String code, Integer errorCode, String errorMessage

// available constructors:
new BusinessException(String message)                    // 1. message only
new BusinessException(String message, Throwable cause)   // 2. message + cause
new BusinessException(String code, String message)       // 3. error code + message ← recommended default
new BusinessException(Integer errorCode, String message) // 4. numeric error code + message
new BusinessException(Integer errorCode, String message, Throwable cause) // 5. numeric code + message + cause

// ⚠️ There is NO (String code, String message, Throwable cause) constructor!
// To keep cause information, fold e.getMessage() into the message:
throw new BusinessException("JSON_ERROR", "Failed to parse: " + e.getMessage());
```

### BasePO<ID> is generic (strongly typed IDs)

```java
// BasePO<ID extends Serializable> is generic; getId() returns the strongly typed ID (no longer Serializable)
// When a PO declares extends BasePO<Long>, getId() returns Long directly — no (Long) cast needed
public class OrderPO extends BasePO<Long> { ... }

// The ID must thread through all four layers with one consistent type:
//   PO: BasePO<Long>  →  IService<T, Long>  →  BaseServiceImpl<M, T, Long>  →  Controller <S, T, Long>
// UUID/String keys likewise use BasePO<UUID> / BasePO<String>
// Serializable as the all-chain key type is forbidden; do not cast to mask type errors
```

**MyBatis-Plus reflective write-back trap (important)**: when `ASSIGN_ID` reflectively assigns the id field it may land an `Integer` object (bypassing the generic check), so RepositoryImpl `save()` back-fills the aggregate-root ID after insert with `((Number) po.getId()).longValue()` instead of a raw `(Long)` cast — otherwise a runtime CCE:

```java
// ✅ recommended: Number bridge, guards against MP writing back an Integer
entity.setId(((Number) po.getId()).longValue());

// ❌ old form (valid pre-generics; now inaccurate)
entity.setId((Long) po.getId());
```

### IdCodec<ID> SPI and Controller genericization

- The old `resolveId(String)` (guessing from MP `IdType`) has been removed, replaced by the `IdCodec<ID>` SPI: one codec per aggregate, reflectively assembled per the Controller's declared `<ID>`. Built-ins: `LongIdCodec` / `UuidIdCodec` / `StringIdCodec`; custom Hashids or value-object keys implement their own `IdCodec<ID>`.
- The framework's generic base controllers are `<S, T, ID>`: read-only resources extend `BaseReadOnlyController<S,T,ID>`, back-office CRUD extends `BaseAdminCrudController<S,T,ID>`. Both work on a PO through an `IService<T, ID>` — the shape of ANEMIC and `generate-code` projects. The `init-project` RICH scaffold (aggregate + plain Service + explicit Controller) does not use them. In either shape, sensitive APIs such as funds/approvals/cross-aggregate writes define explicit endpoints + permissions and do not inherit the generic write endpoints.

### What a response looks like

`ApiResponse<T>` serializes as `{"code", "message", "data", "timestamp", "success", "failure"}`; a business error adds `errCode`.

| Situation | HTTP status | Body (FastDDD 1.1.3) |
|---|---|---|
| `ApiResponse.success(data)` | 200 | `code: 200`, payload in `data`, `success: true` |
| `BusinessException(code, message)` | 400 | `code: 400`, the string code in `errCode` |
| `BusinessException(404, message)` / `(500, …)` | 404 / 500 | any other numeric code is sent as 400 |
| Request without a valid token on a protected endpoint | 401 | `code: 401`, `message: 未认证，请先登录`, `path` |
| Request to an address that has no handler and is not stopped by authentication | **500** | `code: 500`, `message: 系统内部错误` — there is no 404 |
| Public address called with a method it does not map (`GET /api/auth/code/send`) | 500 | same |
| Failed login (`POST /api/auth/login`) | **200** | `code: 401`, `message: 认证失败`, `data: null` |

The login status is the one to watch: a client that checks only the HTTP status treats a failed login as success. Branch on `code` instead.
