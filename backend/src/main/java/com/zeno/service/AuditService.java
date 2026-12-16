package com.zeno.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Writes security-relevant events to the dedicated {@code AUDIT} logger.
 *
 * <p>Audit lines are structured {@code key=value} pairs so they are easy to
 * grep and ship to a log collector. They never contain passwords, password
 * hashes, JWTs or request bodies. Free-text values are sanitized to prevent log
 * injection through newlines or control characters.</p>
 */
@Service
public class AuditService {

    private static final Logger AUDIT = LoggerFactory.getLogger("AUDIT");
    private static final int MAX_VALUE_LENGTH = 80;

    public void registrationSucceeded(Long userId, String username, String clientIp) {
        AUDIT.info("event=REGISTER outcome=SUCCESS actorId={} actor={} target=user:{} ip={}",
                userId, safe(username), userId, safe(clientIp));
    }

    public void registrationFailed(String username, String reason, String clientIp) {
        AUDIT.warn("event=REGISTER outcome=FAILURE reason={} actor={} ip={}",
                safe(reason), safe(username), safe(clientIp));
    }

    public void loginSucceeded(Long userId, String username, String clientIp) {
        AUDIT.info("event=LOGIN outcome=SUCCESS actorId={} actor={} ip={}",
                userId, safe(username), safe(clientIp));
    }

    public void loginFailed(String identifier, String clientIp) {
        AUDIT.warn("event=LOGIN outcome=FAILURE reason=invalid_credentials actor={} ip={}",
                safe(identifier), safe(clientIp));
    }

    public void logout(Long userId, String username, String clientIp) {
        AUDIT.info("event=LOGOUT outcome=SUCCESS actorId={} actor={} ip={}",
                userId, safe(username), safe(clientIp));
    }

    public void passwordChanged(Long userId, String username, String clientIp) {
        AUDIT.info("event=PASSWORD_CHANGE outcome=SUCCESS actorId={} actor={} ip={}",
                userId, safe(username), safe(clientIp));
    }

    public void passwordChangeFailed(Long userId, String username, String reason, String clientIp) {
        AUDIT.warn("event=PASSWORD_CHANGE outcome=FAILURE reason={} actorId={} actor={} ip={}",
                safe(reason), userId, safe(username), safe(clientIp));
    }

    public void rateLimitExceeded(String rule, String clientIp, String path) {
        AUDIT.warn("event=RATE_LIMIT outcome=REJECTED rule={} ip={} path={}",
                safe(rule), safe(clientIp), safe(path));
    }

    public void adminUsersListed(String clientIp, int page, int size) {
        AUDIT.info("event=ADMIN_USERS_LIST outcome=SUCCESS ip={} page={} size={}",
                safe(clientIp), page, size);
    }

    public void websiteUpdated(Long userId, Long websiteId, String clientIp) {
        AUDIT.info("event=WEBSITE_UPDATE outcome=SUCCESS actorId={} target=website:{} ip={}",
                userId, websiteId, safe(clientIp));
    }

    public void websiteDeleted(Long userId, Long websiteId, String clientIp) {
        AUDIT.info("event=WEBSITE_DELETE outcome=SUCCESS actorId={} target=website:{} ip={}",
                userId, websiteId, safe(clientIp));
    }

    public void uploadStarted(Long userId, Long websiteId, Long deploymentId, String clientIp) {
        AUDIT.info("event=UPLOAD_START outcome=ACCEPTED actorId={} target=deployment:{} websiteId={} ip={}",
                userId, deploymentId, websiteId, safe(clientIp));
    }

    public void uploadPublished(Long userId, Long websiteId, Long deploymentId, int version, String clientIp) {
        AUDIT.info("event=DEPLOYMENT outcome=PUBLISHED actorId={} websiteId={} target=deployment:{} version={} ip={}",
                userId, websiteId, deploymentId, version, safe(clientIp));
    }

    public void uploadFailed(Long userId, Long websiteId, Long deploymentId, String reason, String clientIp) {
        AUDIT.warn("event=DEPLOYMENT outcome=FAILED reason={} actorId={} websiteId={} target=deployment:{} ip={}",
                safe(reason), userId, websiteId, deploymentId, safe(clientIp));
    }

    public void deploymentStatusChanged(Long userId, Long deploymentId, String fromStatus, String toStatus,
                                        String clientIp) {
        AUDIT.info("event=DEPLOYMENT_STATUS actorId={} target=deployment:{} from={} to={} ip={}",
                userId, deploymentId, safe(fromStatus), safe(toStatus), safe(clientIp));
    }

    /**
     * Strips control characters (which could forge additional log lines) and
     * truncates overly long values.
     */
    static String safe(String value) {
        if (value == null) {
            return "-";
        }
        StringBuilder builder = new StringBuilder(Math.min(value.length(), MAX_VALUE_LENGTH));
        for (int i = 0; i < value.length() && builder.length() < MAX_VALUE_LENGTH; i++) {
            char c = value.charAt(i);
            builder.append(Character.isISOControl(c) ? '_' : c);
        }
        return builder.toString();
    }
}
