# External integrations

> Webhooks, payment callbacks and optional external services. Part of the `fastddd-development` skill.

## External integrations

### ConditionalOnProperty + ObjectProvider injection

Optional external services: the interface lives in the application/domain layer, the implementation registers via `@ConditionalOnProperty`, and consumers inject an `ObjectProvider<T>`. Constructor-`@Autowired` of optional Beans directly is forbidden.

### Webhook idempotency: terminal-state check + optimistic lock

Two layers: the application layer checks the terminal state before processing (already-processed returns 200); the DB layer treats updateById conflicts as concurrent-already-processed.

### No external HTTP calls inside @Transactional

Signature verification / external calls go outside the transaction; only DB changes stay inside.

### Webhook body reading

Use `readNBytes(maxSize)` to bound the size. `readLine()` (drops `\n`) and `readAllBytes()` (unbounded) are forbidden.

### External credential null/blank checks

Check null/blank before use; empty strings passed to SDKs behave unpredictably.

### Public endpoint security (payment callbacks / webhooks)

Endpoints needing `permitAll()` (payment callbacks, third-party webhooks) must implement signature verification:

```java
@Component
public class PaymentCallbackVerifier {
    @Value("${payment.hmac.secret:}")
    private String hmacSecret;

    public void verify(PaymentCallbackRequest request, BigDecimal expectedAmount) {
        // 1. HMAC secret must be configured
        if (hmacSecret.isBlank()) throw new BusinessException("PAYMENT_CONFIG_ERROR", "HMAC secret not configured");
        // 2. required-field validation
        if (request.getSignature() == null || request.getTimestamp() == null) throw ...;
        // 3. timestamp-window check (e.g. 300 seconds)
        if (Duration.between(request.getTimestamp(), Instant.now()).abs().getSeconds() > 300) throw ...;
        // 4. amount consistency check
        if (request.getAmount().compareTo(expectedAmount) != 0) throw ...;
        // 5. HMAC-SHA256 signature verification (constant-time comparison)
        String computed = HmacUtils.hmacSha256Hex(hmacSecret, canonicalPayload);
        if (!MessageDigest.isEqual(computed.getBytes(), request.getSignature().getBytes())) throw ...;
    }
}
```

**Core rule**: `permitAll()` + no signature verification = anyone can forge requests. This is a CRITICAL security hole.
