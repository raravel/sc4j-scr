package org.fogofwarlabs.sc4j.scr.client.world;

import org.fogofwarlabs.sc4j.engine.client.view.ContentNames;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.scr.client.ui.text.StatText;
import org.fogofwarlabs.sc4j.scr.content.ScrUnits;
import org.jetbrains.annotations.NotNull;

/**
 * Names SC:R's content for the game screen, SC:R's {@link ContentNames}: a unit type by its map name, else by its {@code stat_txt} name
 * ({@link StatText#getUnitName(ScrGameView, int)}); other content by its content id.
 */
public final class ScrContentNames implements ContentNames {
    private final @NotNull ScrGameView view;
    private final @NotNull StatText statText;

    /**
     * Creates a {@link ScrContentNames} instance.
     *
     * @param view     the game view, whose map may rename unit types
     * @param statText the {@code stat_txt} table of the text locale
     */
    public ScrContentNames(@NotNull ScrGameView view, @NotNull StatText statText) {
        this.view     = view;
        this.statText = statText;
    }

    /**
     * Returns the shown name of a content type.
     *
     * @param type the content type
     * @return the name
     * @throws IllegalArgumentException if a unit type is not an SC:R unit type
     */
    @Override
    public @NotNull String getName(@NotNull ContentType type) {
        if (type instanceof UnitType unitType) {
            return this.statText.getUnitName(this.view, ScrUnits.getNativeId(unitType));
        }

        return type.getId().toString();
    }
}
