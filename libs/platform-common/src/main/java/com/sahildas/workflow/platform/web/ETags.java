package com.sahildas.workflow.platform.web;

import com.sahildas.workflow.platform.error.PreconditionFailedException;
import org.springframework.lang.Nullable;

/**
 * Optimistic-concurrency helpers. The entity's {@code @Version} is exposed as a strong ETag;
 * clients send it back in {@code If-Match} so a write based on stale data fails with 412
 * instead of silently overwriting someone else's change.
 */
public final class ETags {

    private ETags() {
    }

    public static String of(long version) {
        return "\"" + version + "\"";
    }

    /** No-op when {@code ifMatch} is absent; {@code *} matches any version. */
    public static void requireMatch(@Nullable String ifMatch, @Nullable Long currentVersion) {
        if (ifMatch == null || ifMatch.isBlank() || "*".equals(ifMatch.trim())) {
            return;
        }
        String current = of(currentVersion == null ? 0L : currentVersion);
        for (String candidate : ifMatch.split(",")) {
            String tag = candidate.trim();
            if (tag.startsWith("W/")) {
                tag = tag.substring(2);
            }
            if (tag.equals(current)) {
                return;
            }
        }
        throw new PreconditionFailedException(
                "If-Match " + ifMatch + " does not match current version " + current
                        + ". Reload the resource and try again.");
    }
}
