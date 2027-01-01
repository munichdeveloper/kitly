package de.atstck.kitly.mail;

import de.atstck.kitly.service.mail.MailSenderProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Service-to-service mail relay for connected apps (e.g. the DSB website, kitly#63 / dsb-new#110).
 *
 * The calling app renders subject and HTML itself (its own branding); Kitly sends it through the
 * configured {@link MailSenderProvider} (kitly-mail in production), so the app needs no mail
 * credentials of its own. Authenticated by its own service keys (KITLY_INTERNAL_MAIL_SERVICE_KEYS,
 * separate from the entitlement keys so a key only grants what its app needs), never by a user JWT.
 * Without configured keys the endpoint does not exist (404).
 */
@RestController
@RequestMapping("/api/internal/mail")
public class InternalMailController {

    static final String KEY_HEADER = "X-Kitly-Service-Key";
    static final int MAX_SUBJECT_LENGTH = 200;
    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_HTML_LENGTH = 200_000;
    // Deliberately simple: one address, no display name, no line breaks (header injection).
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s<>,;\"]{1,64}@[A-Za-z0-9.-]{1,253}\\.[A-Za-z]{2,}$");
    private static final Logger log = LoggerFactory.getLogger(InternalMailController.class);

    public record SendRequest(String to, String toName, String subject, String html, String fromName) { }

    private final MailSenderProvider mailSender;
    private final List<byte[]> serviceKeys;

    public InternalMailController(MailSenderProvider mailSender,
                                  @Value("${kitly.internal.mail-service-keys:}") String serviceKeys) {
        this.mailSender = mailSender;
        this.serviceKeys = Arrays.stream(serviceKeys == null ? new String[0] : serviceKeys.split(","))
                .map(String::trim)
                .filter(key -> key.length() >= 32)
                .map(key -> key.getBytes(StandardCharsets.UTF_8))
                .toList();
    }

    @PostMapping("/send")
    public ResponseEntity<Map<String, Object>> send(@RequestHeader(value = KEY_HEADER, required = false) String key,
                                                    @RequestBody(required = false) SendRequest request) {
        if (serviceKeys.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        if (!authorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(CacheControl.noStore()).build();
        }
        String problem = validate(request);
        if (problem != null) {
            return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(Map.of("error", problem));
        }

        String toName = blankToNull(request.toName()) == null ? request.to() : request.toName().trim();
        try {
            mailSender.sendHtmlMail(request.to().trim(), toName, request.subject().trim(), request.html(),
                    blankToNull(request.fromName()));
        } catch (RuntimeException e) {
            log.error("Internal mail relay failed for {}", request.to(), e);
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).cacheControl(CacheControl.noStore())
                    .body(Map.of("error", "Mail could not be sent"));
        }
        log.info("Internal mail relay sent '{}' to {}", request.subject().trim(), request.to().trim());
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(Map.of("status", "SENT"));
    }

    private static String validate(SendRequest request) {
        if (request == null) return "Body is required";
        if (request.to() == null || !EMAIL.matcher(request.to().trim()).matches()) return "to must be one valid email address";
        if (request.subject() == null || request.subject().isBlank()) return "subject is required";
        if (request.subject().length() > MAX_SUBJECT_LENGTH || hasLineBreak(request.subject())) return "subject is invalid";
        if (request.html() == null || request.html().isBlank()) return "html is required";
        if (request.html().length() > MAX_HTML_LENGTH) return "html is too large";
        if (!validName(request.toName())) return "toName is invalid";
        if (!validName(request.fromName())) return "fromName is invalid";
        return null;
    }

    private static boolean validName(String name) {
        return name == null || (name.length() <= MAX_NAME_LENGTH && !hasLineBreak(name));
    }

    private static boolean hasLineBreak(String value) {
        return value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private boolean authorized(String key) {
        if (key == null) return false;
        byte[] candidate = key.trim().getBytes(StandardCharsets.UTF_8);
        return serviceKeys.stream().anyMatch(configured -> MessageDigest.isEqual(configured, candidate));
    }
}
