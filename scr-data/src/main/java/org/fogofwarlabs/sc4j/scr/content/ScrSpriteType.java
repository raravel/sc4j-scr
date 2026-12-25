package org.fogofwarlabs.sc4j.scr.content;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.jetbrains.annotations.NotNull;

/**
 * Identifies one sprite type of the SC:R content: a sprites.dat entry, the overlay group of images that one SC:R sprite draws. The engine has
 * no sprite kind. The SC:R mod registers this kind ({@link #KIND}) and the sprite types of {@link ScrSprites}.
 */
public final class ScrSpriteType extends ContentType {
    /**
     * The content kind of the SC:R sprite types.
     */
    public static final @NotNull ContentKind<ScrSpriteType> KIND = new ContentKind<>("sprites", ScrSpriteType::new);

    /**
     * Creates a {@link ScrSpriteType} instance.
     *
     * @param id the content id
     */
    public ScrSpriteType(@NotNull ContentId id) {
        super(id);
    }


    /**
     * @return the kind of the SC:R sprite types, {@link #KIND}
     */
    @Override
    public @NotNull ContentKind<ScrSpriteType> getKind() {
        return KIND;
    }
}
