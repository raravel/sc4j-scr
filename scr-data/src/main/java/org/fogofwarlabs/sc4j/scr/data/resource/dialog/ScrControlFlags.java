package org.fogofwarlabs.sc4j.scr.data.resource.dialog;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Holds the flag names of an SC:R interface control, such as {@code WS_VISIBLE}, in the order of the file: the value of
 * {@link ScrControlProperties#FLAGS}.
 */
public final class ScrControlFlags {
    /**
     * The flags of a control without flags.
     */
    public static final @NotNull ScrControlFlags NONE = new ScrControlFlags(Set.of());

    /**
     * Creates a {@link ScrControlFlags} instance of flag names.
     *
     * @param names the flag names, copied in their iteration order
     * @return the created {@link ScrControlFlags} instance
     */
    public static @NotNull ScrControlFlags of(@NotNull Set<@NotNull String> names) {
        return names.isEmpty() ? NONE : new ScrControlFlags(Collections.unmodifiableSet(new LinkedHashSet<>(names)));
    }

    /**
     * Reads the flags of a control from the parsed JSON value of its {@code flags} field: a list whose strings are the flag names; other
     * entries name no flag.
     *
     * @param value    the parsed JSON value
     * @param location the location of the value, for diagnostics
     * @return the flags
     * @throws IOException if the value is not a list
     */
    public static @NotNull ScrControlFlags read(@NotNull Object value, @NotNull String location) throws IOException {
        if (!(value instanceof List<?> entries)) {
            throw Exceptions.newIOException("{0}: the control flags are not a list.", location);
        }

        Set<String> names = new LinkedHashSet<>();

        for (Object entry : entries) {
            if (entry instanceof String name) {
                names.add(name);
            }
        }

        return of(names);
    }


    private final @NotNull Set<@NotNull String> names;

    private ScrControlFlags(@NotNull Set<@NotNull String> names) {
        this.names = names;
    }

    /**
     * @return the flag names in the order of the file, unmodifiable
     */
    public @NotNull Set<@NotNull String> getNames() {
        return this.names;
    }


    /**
     * Checks whether a flag is set.
     *
     * @param name a flag name, for example {@code WS_VISIBLE}
     * @return {@code true} if the flag is set, {@code false} otherwise
     */
    public boolean contains(@NotNull String name) {
        return this.names.contains(name);
    }

    /**
     * Checks whether another object holds the same flag names.
     *
     * @param other the other object
     * @return {@code true} if the other object is a {@link ScrControlFlags} with the same names, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof ScrControlFlags flags && this.names.equals(flags.names);
    }

    /**
     * @return the hash code of the flag names
     */
    @Override
    public int hashCode() {
        return this.names.hashCode();
    }

    /**
     * @return the flag names
     */
    @Override
    public @NotNull String toString() {
        return this.names.toString();
    }
}
