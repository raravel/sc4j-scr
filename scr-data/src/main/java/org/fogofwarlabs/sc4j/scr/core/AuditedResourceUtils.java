package org.fogofwarlabs.sc4j.scr.core;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.io.DigestUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Checks resource contents against the SHA-256 digests of their audited assets.
 */
public final class AuditedResourceUtils {
    /**
     * Returns the resource if it is the audited asset.
     *
     * @param contents      the resource bytes
     * @param digest        the lowercase hexadecimal SHA-256 digest of the audited asset
     * @param messagePrefix the exception message, followed by {@code ": "} and the actual digest
     * @return {@code contents}
     * @throws UnsupportedOperationException if the digest differs
     */
    public static byte @NotNull [] require(byte @NotNull [] contents, @NotNull String digest, @NotNull String messagePrefix) {
        String actual = DigestUtils.sha256Hex(contents);

        if (!actual.equals(digest)) {
            throw Exceptions.newUnsupportedOperationException("{0}: {1}", messagePrefix, actual);
        }

        return contents;
    }


    private AuditedResourceUtils() {
    }
}
