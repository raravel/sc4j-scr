package org.fogofwarlabs.sc4j.scr.game.test;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.AnimationSet;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentRegistry;
import org.fogofwarlabs.sc4j.engine.content.table.GameContent;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedGraphics;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedUnitTypes;
import org.fogofwarlabs.sc4j.scr.content.ScrContentIds;
import org.fogofwarlabs.sc4j.scr.content.load.ScrContentImporter;
import org.fogofwarlabs.sc4j.scr.data.format.dat.*;
import org.fogofwarlabs.sc4j.scr.data.format.text.TblFile;
import org.fogofwarlabs.sc4j.scr.game.player.*;
import org.fogofwarlabs.sc4j.scr.game.state.ContextExpansion;
import org.fogofwarlabs.sc4j.scr.game.state.GameContextBytes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;
import java.util.function.Supplier;

/**
 * Creates per-player storage views for tests that run outside a game.
 * <p>
 * Each call creates its own engine content of the SC:R shape: twelve players, every DAT entry of zeroed DAT tables and the SC:R per-player
 * properties.
 */
public final class PlayerProgressTestUtils {
    /**
     * The animation library of the empty DAT tables: one set without animations, which every image entry {@code 0} names.
     */
    private static final @NotNull AnimationLibrary ANIMATIONS = new AnimationLibrary(
            List.of(), List.of(), List.of(new AnimationSet.Builder(ContentId.of(ScrContentIds.NAMESPACE, "empty")).build())
    );
    /**
     * An {@code images.tbl} without strings: its string count only.
     */
    private static final byte @NotNull [] EMPTY_IMAGE_NAMES = new byte[Short.BYTES];

    /**
     * The definition of the per-player tables, built once from zeroed DAT tables.
     */
    private static final @NotNull ContentDefinition DEFINITION = createDefinition();

    /**
     * Creates a {@link GameContent} instance of the SC:R shape with every value at its initial value.
     *
     * @return the created {@link GameContent} instance
     */
    public static @NotNull GameContent createGameContent() {
        return GameContent.create(DEFINITION, ScrContentImporter.PLAYER_COUNT);
    }

    /**
     * Creates a {@link PlayerUpgrades} instance over the per-player tables of a new content with its own expansion BYTE and no game context.
     * <p>
     * An access that addresses a byte outside the upgrade tables stops.
     *
     * @param expansionEnabled whether the expansion BYTE of the game context is nonzero
     * @return the created {@link PlayerUpgrades} instance
     */
    public static @NotNull PlayerUpgrades createPlayerUpgrades(boolean expansionEnabled) {
        return createPlayerUpgrades(new ContextExpansion(expansionEnabled), null);
    }

    /**
     * Creates a {@link PlayerUpgrades} instance over the per-player tables of a new content.
     *
     * @param expansion the expansion BYTE of the game context
     * @param context   supplies the view of the whole game context, or {@code null} when no game context exists
     * @return the created {@link PlayerUpgrades} instance
     */
    public static @NotNull PlayerUpgrades createPlayerUpgrades(@NotNull ContextExpansion expansion, @Nullable Supplier<GameContextBytes> context) {
        return new PlayerUpgrades(createGameContent().getPlayerTable(UpgradeType.KIND), expansion, context);
    }

    /**
     * Creates a {@link PlayerTechnology} instance over the per-player tables of a new content with the normal game defaults, its own expansion
     * BYTE and no game context.
     * <p>
     * An access that addresses a byte outside the technology tables stops.
     *
     * @param expansionEnabled whether the expansion BYTE of the game context is nonzero
     * @return the created {@link PlayerTechnology} instance
     */
    public static @NotNull PlayerTechnology createPlayerTechnology(boolean expansionEnabled) {
        return createPlayerTechnology(new ContextExpansion(expansionEnabled), null);
    }

    /**
     * Creates a {@link PlayerTechnology} instance over the per-player tables of a new content with the normal game defaults.
     *
     * @param expansion the expansion BYTE of the game context
     * @param context   supplies the view of the whole game context, or {@code null} when no game context exists
     * @return the created {@link PlayerTechnology} instance
     */
    public static @NotNull PlayerTechnology createPlayerTechnology(@NotNull ContextExpansion expansion,
                                                                   @Nullable Supplier<GameContextBytes> context) {
        return new PlayerTechnology(createGameContent().getPlayerTable(TechType.KIND), expansion, context);
    }

    /**
     * Creates a {@link PlayerUnitAvailability} instance over the per-player tables of a new content, allowing every unit type for every player.
     *
     * @return the created {@link PlayerUnitAvailability} instance
     */
    public static @NotNull PlayerUnitAvailability createPlayerUnitAvailability() {
        return new PlayerUnitAvailability(createGameContent().getPlayerTable(UnitType.KIND));
    }

    /**
     * Creates a {@link PlayerUnitCounts} instance over the unit counts of a new content, every counter zero and no linked successor.
     *
     * @return the created {@link PlayerUnitCounts} instance
     */
    public static @NotNull PlayerUnitCounts createPlayerUnitCounts() {
        return PlayerUnitCounts.ofUnitCounts(createGameContent().getPlayerTable(UnitType.KIND));
    }

    /**
     * Creates a {@link UnitAccounting} instance over the per-player tables of a new content with zeroed per-player state.
     *
     * @return the created {@link UnitAccounting} instance
     */
    public static @NotNull UnitAccounting createUnitAccounting() {
        return new UnitAccounting(createGameContent().getPlayerTable(UnitType.KIND));
    }

    /**
     * Creates a {@link PlayerScores} instance over the per-player tables of a new content with every counter zero.
     *
     * @return the created {@link PlayerScores} instance
     */
    public static @NotNull PlayerScores createPlayerScores() {
        return new PlayerScores(createGameContent().getPlayerTable(UnitType.KIND));
    }

    private static @NotNull ContentDefinition createDefinition() {
        ContentRegistry registry = new ContentRegistry();

        try {
            new ScrContentImporter(createTable(UnitsDat.createSchema()), createTable(WeaponsDat.createSchema()),
                                   createTable(FlingyDat.createSchema()), createTable(SpritesDat.createSchema()),
                                   createTable(ImagesDat.createSchema()), createTable(OrdersDat.createSchema()),
                                   createTable(UpgradesDat.createSchema()), createTable(TechdataDat.createSchema()),
                                   createTable(SfxdataDat.createSchema()),
                                   ANIMATIONS, TblFile.parse(EMPTY_IMAGE_NAMES), new ScrAddedUnitTypes(),
                                   new ScrAddedGraphics(ANIMATIONS.getSets().getCount()))
                    .register(registry);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }

        PlayerProgressColumns.register(registry);

        return registry.build();
    }

    private static @NotNull DatTable createTable(@NotNull DatSchema schema) throws IOException {
        return schema.parse(new byte[schema.getExpectedSize()]);
    }


    private PlayerProgressTestUtils() {
    }
}
