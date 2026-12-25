package org.fogofwarlabs.sc4j.scr.game.sprite.script.load;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.AnimationKind;
import org.fogofwarlabs.sc4j.scr.content.ScrContentIds;
import org.fogofwarlabs.sc4j.scr.data.format.iscript.IscriptHeader;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the animation kinds of the iscript: one per native animation byte, {@code Init} ({@code 0}) through {@code Enable} ({@code 27}), with
 * the content ID {@code scr:iscript-<name>}. The iscript library lists them after the engine kinds; the iscript state of an image keeps the
 * native animation byte, not the library index.
 */
public final class ScrAnimationKinds {
    /**
     * The number of native animation bytes with a name.
     */
    public static final int COUNT = IscriptHeader.ANIMATION_TYPE_NAMES.length;

    private static final @NotNull List<@NotNull AnimationKind> TYPE_LIST;

    static {
        List<AnimationKind> kinds = new ArrayList<>(COUNT);

        for (String name : IscriptHeader.ANIMATION_TYPE_NAMES) {
            kinds.add(new AnimationKind(ScrContentIds.of("iscript " + name)));
        }

        TYPE_LIST = List.copyOf(kinds);
    }

    /**
     * Returns the animation kind of a native animation byte.
     *
     * @param nativeType the native animation byte, from {@code 0} to {@code COUNT - 1}
     * @return the animation kind
     * @throws IllegalArgumentException if the byte has no name
     */
    public static @NotNull AnimationKind get(int nativeType) {
        if (nativeType < 0 || nativeType >= COUNT) {
            throw Exceptions.newIllegalArgumentException("Invalid iscript animation: {0}", nativeType);
        }

        return TYPE_LIST.get(nativeType);
    }

    /**
     * @return every animation kind in native order
     */
    public static @NotNull List<@NotNull AnimationKind> getTypes() {
        return TYPE_LIST;
    }


    private ScrAnimationKinds() {
    }
}
