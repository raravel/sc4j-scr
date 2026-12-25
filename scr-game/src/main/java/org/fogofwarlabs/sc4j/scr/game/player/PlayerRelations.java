package org.fogofwarlabs.sc4j.scr.game.player;

import org.fogofwarlabs.sc4j.base.binary.LittleEndianUtils;
import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.PlayerRelation;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.scr.game.visibility.SightCoverage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;

/**
 * Retains player alliance bytes and shared-vision masks, initialized from player types, forces and teams.
 * <p>
 * The relations of the game that holds them ({@link PlayerTable#setPlayerRelations}) are mirrored into the engine relations of its engine game
 * ({@link Game#getRelations()}): when they are installed every ordered pair of different players, and then each pair a change touches. An alliance
 * BYTE of {@link #ENEMY} is an engine {@link PlayerRelation#ENEMY}, any other BYTE an engine {@link PlayerRelation#ALLY}; bit {@code q} of the
 * shared-vision DWORD of player {@code p} is whether {@code p} shares its vision with {@code q}. The engine keeps a player its own ally that shares
 * its vision with itself, so the diagonal is not mirrored.
 */
public final class PlayerRelations {
    /**
     * Alliance BYTE: the target is an enemy.
     */
    public static final int ENEMY = 0;
    /**
     * Alliance BYTE: the target is an ally.
     */
    public static final int ALLIED = 1;
    /**
     * Alliance BYTE: the target is an ally sharing victory.
     */
    public static final int ALLIED_VICTORY = 2;

    /**
     * Context offset of the alliance bytes, {@link PlayerTable#PLAYER_SLOTS} source rows of as many targets.
     */
    public static final int ALLIANCE_OFFSET = 0xE544;
    /**
     * Context offset of the shared-vision DWORDs, one per player.
     */
    public static final int SHARED_VISION_OFFSET = 0xFC;
    /**
     * The context offset after the alliance bytes.
     */
    private static final int ALLIANCE_END = ALLIANCE_OFFSET + PlayerTable.PLAYER_SLOTS * PlayerTable.PLAYER_SLOTS;
    /**
     * The context offset after the shared-vision DWORDs.
     */
    private static final int SHARED_VISION_END = SHARED_VISION_OFFSET + PlayerTable.PLAYER_SLOTS * Integer.BYTES;

    /**
     * Force flag: the force members are allied.
     */
    private static final int FORCE_ALLIED = 0x02;
    /**
     * Force flag: the force members share victory.
     */
    private static final int FORCE_ALLIED_VICTORY = 0x04;
    /**
     * Force flag: the force members share vision.
     */
    private static final int FORCE_SHARED_VISION = 0x08;
    /**
     * The allies option value that allows alliances.
     */
    private static final int ALLIES_ALLOWED = 1;
    /**
     * The mask of an unsigned byte: a player-type, force or force-flag byte, or one byte of a shared-vision DWORD.
     */
    private static final int BYTE_MASK = 0xFF;
    /**
     * The multiplier that folds each alliance byte and shared-vision DWORD into the diagnostic hash.
     */
    private static final int HASH_MULTIPLIER = 31;

    /**
     * Tests whether the game options allow alliances: the allies option is {@value #ALLIES_ALLOWED} and the tournament option is clear.
     *
     * @param alliesOption     the allies option byte
     * @param tournamentOption the tournament option byte
     * @return {@code true} if the options allow alliances, {@code false} otherwise
     */
    public static boolean areAlliancesAllowed(int alliesOption, int tournamentOption) {
        return alliesOption == ALLIES_ALLOWED && tournamentOption == 0;
    }

    /**
     * Checks whether a game-context offset lies in the relation tables.
     *
     * @param contextOffset a game-context offset
     * @return {@code true} if the offset lies in the alliance bytes or the shared-vision DWORDs, {@code false} otherwise
     */
    public static boolean hasContextOffset(int contextOffset) {
        return hasAllianceOffset(contextOffset) || contextOffset >= SHARED_VISION_OFFSET && contextOffset < SHARED_VISION_END;
    }

    /**
     * Checks whether a game-context offset lies in the alliance bytes.
     *
     * @param contextOffset a game-context offset
     * @return {@code true} if the offset lies in the alliance bytes, {@code false} otherwise
     */
    public static boolean hasAllianceOffset(int contextOffset) {
        return contextOffset >= ALLIANCE_OFFSET && contextOffset < ALLIANCE_END;
    }


    private final byte @NotNull [] @NotNull [] alliances;
    private final int @NotNull [] sharedVision;

    /**
     * The engine game whose relations mirror these, or {@code null} while no game holds them.
     */
    private @Nullable Game mirror;

    /**
     * Creates a {@link PlayerRelations} instance for a game without map force settings and without Top vs Bottom teams.
     *
     * @param playerTypes           the player-type BYTEs of every slot at the game start
     * @param alliedComputerPlayers whether the computer players are allied with each other
     * @param forceSettings         whether the game uses the map's force settings
     * @param teamSettings          whether the game is a Top vs Bottom game
     * @throws UnsupportedOperationException if force or team relations are requested
     */
    public PlayerRelations(int @NotNull [] playerTypes, boolean alliedComputerPlayers, boolean forceSettings, boolean teamSettings) {
        this(playerTypes, new int[PlayerTable.PLAYER_SLOTS], alliedComputerPlayers, null, false);

        if (forceSettings || teamSettings) {
            throw Exceptions.newUnsupportedOperationException("Native force and team relations require their original override inputs.");
        }
    }

    /**
     * Creates a {@link PlayerRelations} instance, also with map force settings or Top vs Bottom teams.
     * <p>
     * With map settings each force applies its flags: among its human players the alliance becomes {@link #ALLIED_VICTORY} with the allied and
     * allied-victory flags, {@link #ALLIED} with only the allied flag, otherwise {@link #ENEMY} (the diagonal is kept only in that last case); then
     * the shared-vision bits between different human force members are set or cleared according to the shared-vision flag. In Top vs Bottom every
     * pair of non-neutral players with nonzero types gets {@link #ALLIED_VICTORY} and shared vision when their teams are equal, including the
     * diagonal, and {@link #ENEMY} otherwise.
     *
     * @param playerTypes           the player-type BYTEs of every slot at the game start
     * @param playerForces          the player force (team) BYTEs of the player records
     * @param alliedComputerPlayers whether the computer players are allied with each other
     * @param forceFlags            the FORC flag BYTEs of a map-settings game, or {@code null} without map settings
     * @param teamSettings          whether the game is a Top vs Bottom game
     * @throws IllegalArgumentException if an array has the wrong length
     */
    public PlayerRelations(int @NotNull [] playerTypes, int @NotNull [] playerForces,
                           boolean alliedComputerPlayers,
                           int @Nullable [] forceFlags,
                           boolean teamSettings) {
        if (playerTypes.length != PlayerTable.PLAYER_SLOTS || playerForces.length != PlayerTable.PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("Native player relations require twelve player types and forces.");
        }

        if (forceFlags != null && forceFlags.length != PlayerTable.FORCE_COUNT) {
            throw Exceptions.newIllegalArgumentException("Native force relations require four force flag bytes.");
        }

        this.alliances    = new byte[PlayerTable.PLAYER_SLOTS][PlayerTable.PLAYER_SLOTS];
        this.sharedVision = new int[PlayerTable.PLAYER_SLOTS];

        this.mirror = null;

        for (int playerIndex = 0; playerIndex < PlayerTable.PLAYABLE_PLAYER_SLOTS; playerIndex++) {
            this.alliances[playerIndex][playerIndex] = ALLIED;
        }

        for (int playerIndex = PlayerTable.PLAYER_SLOTS - 1; playerIndex >= 0; playerIndex--) {
            this.alliances[PlayerTable.NEUTRAL_PLAYER_ID][playerIndex] = ALLIED;
            this.alliances[playerIndex][PlayerTable.NEUTRAL_PLAYER_ID] = ALLIED;

            if (alliedComputerPlayers && (playerTypes[playerIndex] & BYTE_MASK) == PlayerTypes.COMPUTER) {
                for (int otherPlayer = PlayerTable.PLAYABLE_PLAYER_SLOTS - 1; otherPlayer >= 0; otherPlayer--) {
                    if (otherPlayer != playerIndex && (playerTypes[otherPlayer] & BYTE_MASK) == PlayerTypes.COMPUTER) {
                        this.alliances[playerIndex][otherPlayer] = ALLIED_VICTORY;
                        this.alliances[otherPlayer][playerIndex] = ALLIED_VICTORY;
                    }
                }
            }
        }

        for (int playerIndex = 0; playerIndex < PlayerTable.PLAYER_SLOTS; playerIndex++) {
            this.sharedVision[playerIndex] = 1 << playerIndex;

            int playerType = playerTypes[playerIndex] & BYTE_MASK;

            if (playerType == PlayerTypes.RESCUE_PASSIVE || playerType == PlayerTypes.NEUTRAL) {
                for (int otherPlayer = 0; otherPlayer < PlayerTable.PLAYER_SLOTS; otherPlayer++) {
                    this.alliances[playerIndex][otherPlayer] = ALLIED;
                    this.alliances[otherPlayer][playerIndex] = ALLIED;
                }
            }
        }

        if (forceFlags != null) {
            this.applyForces(playerTypes, playerForces, forceFlags);
        }

        if (teamSettings) {
            this.applyTeams(playerTypes, playerForces);
        }
    }

    /**
     * @param sourcePlayer the source player index
     * @param targetPlayer the target player index
     * @return the alliance BYTE, which tells {@link #ALLIED} and {@link #ALLIED_VICTORY} apart
     */
    public int getAlliance(int sourcePlayer, int targetPlayer) {
        return Byte.toUnsignedInt(this.alliances[sourcePlayer][targetPlayer]);
    }

    /**
     * Sets one alliance BYTE, as the computer script routines do; the engine relations of the holding game mirror it (see the class description).
     *
     * @param sourcePlayer the player whose row changes
     * @param targetPlayer the target player
     * @param alliance     the alliance BYTE
     */
    public void setAlliance(int sourcePlayer, int targetPlayer, int alliance) {
        this.alliances[sourcePlayer][targetPlayer] = (byte) alliance;

        this.mirrorAlliance(sourcePlayer, targetPlayer);
    }

    /**
     * Sets one player's alliance row; the engine relations of the holding game mirror it (see the class description).
     *
     * @param sourcePlayer the player whose row changes
     * @param alliances    the alliance values of every slot
     * @throws IllegalArgumentException if the row does not have one value per slot
     */
    public void setAlliances(int sourcePlayer, int @NotNull [] alliances) {
        if (alliances.length != PlayerTable.PLAYER_SLOTS) {
            throw Exceptions.newIllegalArgumentException("An alliance row has twelve players.");
        }

        for (int targetPlayer = 0; targetPlayer < PlayerTable.PLAYER_SLOTS; targetPlayer++) {
            this.alliances[sourcePlayer][targetPlayer] = (byte) alliances[targetPlayer];

            this.mirrorAlliance(sourcePlayer, targetPlayer);
        }
    }

    /**
     * @param playerIndex the player index
     * @return the player's shared-vision DWORD
     */
    public int getSharedVision(int playerIndex) {
        return this.sharedVision[playerIndex];
    }

    /**
     * Sets one player's shared-vision DWORD; the engine relations of the holding game mirror it (see the class description).
     *
     * @param playerIndex the player index
     * @param mask        the new mask
     */
    public void setSharedVision(int playerIndex, int mask) {
        this.sharedVision[playerIndex] = mask;

        this.mirrorSharedVision(playerIndex);
    }

    /**
     * Makes the sight coverage use these shared-vision DWORDs instead of a copy.
     *
     * @param sight the game's sight coverage
     */
    public void shareVision(@NotNull SightCoverage sight) {
        sight.useSharedVisionMasks(this.sharedVision);
    }

    /**
     * @return a copy of the shared-vision DWORDs of every slot
     */
    public int @NotNull [] getSharedVisionMasks() {
        return this.sharedVision.clone();
    }

    /**
     * @return a copy of the alliance BYTEs in source-player row order
     */
    public byte @NotNull [] getAllianceBytes() {
        byte[] bytes = new byte[PlayerTable.PLAYER_SLOTS * PlayerTable.PLAYER_SLOTS];

        for (int sourcePlayer = 0; sourcePlayer < PlayerTable.PLAYER_SLOTS; sourcePlayer++) {
            System.arraycopy(this.alliances[sourcePlayer], 0, bytes, sourcePlayer * PlayerTable.PLAYER_SLOTS, PlayerTable.PLAYER_SLOTS);
        }

        return bytes;
    }


    /**
     * Reads a byte of the alliance and vision tables by its game-context offset, as an EUD read of the game-data block does.
     *
     * @param contextOffset a game-context offset accepted by {@link #hasContextOffset(int)}
     * @return the unsigned byte
     */
    public int readContextByte(int contextOffset) {
        if (contextOffset >= ALLIANCE_OFFSET) {
            int index = contextOffset - ALLIANCE_OFFSET;

            return Byte.toUnsignedInt(this.alliances[index / PlayerTable.PLAYER_SLOTS][index % PlayerTable.PLAYER_SLOTS]);
        }

        int index = contextOffset - SHARED_VISION_OFFSET;

        return this.sharedVision[index / Integer.BYTES] >>> index % Integer.BYTES * Byte.SIZE & BYTE_MASK;
    }

    /**
     * Writes a byte of the alliance and vision tables by its game-context offset, as an EUD write of the game-data block does; the engine relations
     * of the holding game mirror it (see the class description).
     *
     * @param contextOffset a game-context offset accepted by {@link #hasContextOffset(int)}
     * @param value         the byte value
     */
    public void writeContextByte(int contextOffset, int value) {
        if (contextOffset >= ALLIANCE_OFFSET) {
            int index = contextOffset - ALLIANCE_OFFSET;

            this.alliances[index / PlayerTable.PLAYER_SLOTS][index % PlayerTable.PLAYER_SLOTS] = (byte) value;

            this.mirrorAlliance(index / PlayerTable.PLAYER_SLOTS, index % PlayerTable.PLAYER_SLOTS);

            return;
        }

        int index = contextOffset - SHARED_VISION_OFFSET;
        int shift = index % Integer.BYTES * Byte.SIZE;
        int player = index / Integer.BYTES;

        this.sharedVision[player] = LittleEndianUtils.replaceByte(this.sharedVision[player], shift, value);

        this.mirrorSharedVision(player);
    }

    /**
     * Sets the engine game whose relations mirror these and writes every ordered pair of different players into them; the game's player table
     * calls this when it holds these relations ({@link PlayerTable#setPlayerRelations}).
     *
     * @param game the engine game, or {@code null} to stop mirroring
     */
    void setMirror(@Nullable Game game) {
        this.mirror = game;

        for (int sourcePlayer = 0; sourcePlayer < PlayerTable.PLAYER_SLOTS; sourcePlayer++) {
            for (int targetPlayer = 0; targetPlayer < PlayerTable.PLAYER_SLOTS; targetPlayer++) {
                this.mirrorAlliance(sourcePlayer, targetPlayer);
            }

            this.mirrorSharedVision(sourcePlayer);
        }
    }

    /**
     * Writes the alliance BYTEs of every player and the shared vision masks.
     *
     * @param writer the writer of the snapshot
     */
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        for (byte[] playerAlliances : this.alliances) {
            writer.writeBytes(playerAlliances);
        }

        writer.writeInts(this.sharedVision);
    }

    /**
     * Reads the values written by {@link #writeSnapshot} back, replacing the current values, without writing them into the engine relations.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or holds tables of another size
     */
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        for (byte[] playerAlliances : this.alliances) {
            reader.readBytes(playerAlliances);
        }

        reader.readInts(this.sharedVision);
    }

    /**
     * Folds the retained alliance and vision state into a diagnostic hash.
     *
     * @param hash the preceding diagnostic hash
     * @return the hash including the retained alliance and vision state
     */
    public int computeStateHash(int hash) {
        for (byte[] row : this.alliances) {
            for (byte alliance : row) {
                hash = HASH_MULTIPLIER * hash + Byte.toUnsignedInt(alliance);
            }
        }

        for (int mask : this.sharedVision) {
            hash = HASH_MULTIPLIER * hash + mask;
        }

        return hash;
    }

    /**
     * Writes the alliance BYTE of an ordered pair of players into the engine relations, if a game holds these relations and the pair is two
     * different players of the engine game.
     *
     * @param sourcePlayer the source player index
     * @param targetPlayer the target player index
     */
    private void mirrorAlliance(int sourcePlayer, int targetPlayer) {
        Game game = this.mirror;

        if (game == null || sourcePlayer == targetPlayer || sourcePlayer >= game.getPlayerCount() || targetPlayer >= game.getPlayerCount()) {
            return;
        }

        PlayerRelation relation = this.alliances[sourcePlayer][targetPlayer] == ENEMY ? PlayerRelation.ENEMY : PlayerRelation.ALLY;

        game.getRelations().setRelation(game.getPlayer(sourcePlayer), game.getPlayer(targetPlayer), relation);
    }

    /**
     * Writes the shared-vision DWORD of a player into the engine relations, if a game holds these relations and the player is one of the engine
     * game: bit {@code q} shares the player's vision with player {@code q}.
     *
     * @param playerIndex the player index
     */
    private void mirrorSharedVision(int playerIndex) {
        Game game = this.mirror;

        if (game == null || playerIndex >= game.getPlayerCount()) {
            return;
        }

        int mask = this.sharedVision[playerIndex];

        for (int otherPlayer = 0; otherPlayer < PlayerTable.PLAYER_SLOTS; otherPlayer++) {
            if (otherPlayer != playerIndex && otherPlayer < game.getPlayerCount()) {
                game.getRelations().setSharedVision(game.getPlayer(playerIndex), game.getPlayer(otherPlayer), (mask >>> otherPlayer & 1) != 0);
            }
        }
    }

    private void applyForces(int @NotNull [] playerTypes, int @NotNull [] playerForces, int @NotNull [] forceFlags) {
        for (int force = PlayerTable.FIRST_FORCE; force <= PlayerTable.FORCE_COUNT; force++) {
            int flags = forceFlags[force - PlayerTable.FIRST_FORCE] & BYTE_MASK;
            int alliance = (flags & FORCE_ALLIED) == 0 ? ENEMY : (flags & FORCE_ALLIED_VICTORY) != 0 ? ALLIED_VICTORY : ALLIED;

            for (int playerIndex = 0; playerIndex < PlayerTable.PLAYABLE_PLAYER_SLOTS; playerIndex++) {
                if ((playerForces[playerIndex] & BYTE_MASK) != force || (playerTypes[playerIndex] & BYTE_MASK) != PlayerTypes.HUMAN) {
                    continue;
                }

                for (int otherPlayer = 0; otherPlayer < PlayerTable.PLAYABLE_PLAYER_SLOTS; otherPlayer++) {
                    if (alliance == ENEMY && otherPlayer == playerIndex) {
                        continue;
                    }

                    if ((playerForces[otherPlayer] & BYTE_MASK) == force && (playerTypes[otherPlayer] & BYTE_MASK) == PlayerTypes.HUMAN) {
                        this.alliances[playerIndex][otherPlayer] = (byte) alliance;
                    }
                }
            }

            for (int playerIndex = 0; playerIndex < PlayerTable.PLAYABLE_PLAYER_SLOTS; playerIndex++) {
                if ((playerForces[playerIndex] & BYTE_MASK) != force || (playerTypes[playerIndex] & BYTE_MASK) != PlayerTypes.HUMAN) {
                    continue;
                }

                for (int otherPlayer = 0; otherPlayer < PlayerTable.PLAYABLE_PLAYER_SLOTS; otherPlayer++) {
                    if (otherPlayer == playerIndex ||
                        (playerForces[otherPlayer] & BYTE_MASK) != force ||
                        (playerTypes[otherPlayer] & BYTE_MASK) != PlayerTypes.HUMAN) {
                        continue;
                    }

                    if ((flags & FORCE_SHARED_VISION) != 0) {
                        this.sharedVision[playerIndex] |= 1 << otherPlayer;
                    } else {
                        this.sharedVision[playerIndex] &= ~(1 << otherPlayer);
                    }
                }
            }
        }
    }

    private void applyTeams(int @NotNull [] playerTypes, int @NotNull [] playerForces) {
        for (int playerIndex = 0; playerIndex < PlayerTable.NEUTRAL_PLAYER_ID; playerIndex++) {
            for (int otherPlayer = 0; otherPlayer < PlayerTable.NEUTRAL_PLAYER_ID; otherPlayer++) {
                if ((playerTypes[playerIndex] & BYTE_MASK) == PlayerTypes.NONE || (playerTypes[otherPlayer] & BYTE_MASK) == PlayerTypes.NONE) {
                    continue;
                }

                boolean sameTeam = (playerForces[playerIndex] & BYTE_MASK) == (playerForces[otherPlayer] & BYTE_MASK);

                this.alliances[playerIndex][otherPlayer] = (byte) (sameTeam ? ALLIED_VICTORY : ENEMY);

                if (sameTeam) {
                    this.sharedVision[playerIndex] |= 1 << otherPlayer;
                }
            }
        }
    }
}
