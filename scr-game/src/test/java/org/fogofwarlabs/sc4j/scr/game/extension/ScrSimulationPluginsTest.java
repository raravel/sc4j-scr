package org.fogofwarlabs.sc4j.scr.game.extension;

import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.fogofwarlabs.sc4j.scr.game.terrain.GameMap;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that the simulation plugins of a game close independently: a failing close keeps no other plugin open.
 */
final class ScrSimulationPluginsTest {
    private static final int TILESET = 0;

    /**
     * A plugin that records its close and then fails it with its failure, if it has one.
     */
    private static final class ClosingPlugin implements ScrSimulationPlugin {
        private final @NotNull String name;
        private final @NotNull List<String> closed;
        private final @Nullable RuntimeException failure;

        private ClosingPlugin(@NotNull String name, @NotNull List<String> closed, @Nullable RuntimeException failure) {
            this.name    = name;
            this.closed  = closed;
            this.failure = failure;
        }

        @Override
        public void close() {
            this.closed.add(this.name);

            if (this.failure != null) {
                throw this.failure;
            }
        }
    }

    @Test
    void close_should_close_every_plugin_when_a_close_fails_and_throw_the_first_failure() {
        Game game = Game.create(null, new GameMap(1, 1, TILESET, new int[1]), 0);
        List<String> closed = new ArrayList<>();
        RuntimeException firstFailure = new IllegalStateException("third");
        RuntimeException laterFailure = new IllegalStateException("first");
        ScrSimulationPlugin[] closing = {
                new ClosingPlugin("first", closed, laterFailure),
                new ClosingPlugin("second", closed, null),
                new ClosingPlugin("third", closed, firstFailure)
        };
        ScrSimulationPlugins plugins = new ScrSimulationPlugins(game, closing);

        RuntimeException thrown = Assertions.assertThrows(RuntimeException.class, plugins::close);

        Assertions.assertEquals(List.of("third", "second", "first"), closed, "every plugin closes, in reverse extension order");
        Assertions.assertSame(firstFailure, thrown, "the first failure is thrown");
        Assertions.assertArrayEquals(new Throwable[]{laterFailure}, thrown.getSuppressed(), "the later failure is suppressed");
    }
}
