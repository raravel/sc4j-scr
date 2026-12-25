package org.fogofwarlabs.sc4j.scr.content.table;

import org.fogofwarlabs.sc4j.engine.content.property.ReferenceProperty;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.scr.content.ScrSpriteType;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the typed SC:R properties of the DAT fields that reference another kind without a native "none" entry: the chain from a motion
 * profile (flingy.dat) to its sprite type (sprites.dat) and from a sprite type to its visual type (images.dat). The index of the referenced
 * type is its native entry. Every other SC:R field is an {@code int} property of the native value ({@link ScrDatKind#getProperty(String)}).
 */
public final class ScrContentProperties {
    /**
     * The sprite type of a motion profile: the flingy.dat sprite.
     */
    public static final @NotNull ReferenceProperty<ScrSpriteType> FLINGY_SPRITE = new ReferenceProperty<>("scr.sprite", ScrSpriteType.KIND);
    /**
     * The visual type of a sprite type: the sprites.dat image.
     */
    public static final @NotNull ReferenceProperty<VisualType> SPRITE_IMAGE = new ReferenceProperty<>("scr.image", VisualType.KIND);


    private ScrContentProperties() {
    }
}
