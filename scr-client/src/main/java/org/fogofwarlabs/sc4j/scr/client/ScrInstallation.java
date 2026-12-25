package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.jetbrains.annotations.NotNull;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Holds an opened StarCraft: Remastered installation: its CASC storage, its game data ({@link GameData}: the DAT tables, the iscript and the
 * image names, extended by the content extensions of the running mod) and the resource provider over the storage, which also reads the frames
 * of the images the mods add ({@link ScrResourceProvider#borrow}).
 * <p>
 * The game data owns the storage; closing the installation closes both. Whoever opens an installation closes it: the mod closes the
 * installation of its run, the client one it opened itself; the client's resources only read it ({@link ClientContext}).
 */
public final class ScrInstallation implements AutoCloseable {
    /**
     * Creates a {@link ScrInstallation} instance by opening the storage of an installation and loading its game data; closes the storage again if
     * the data cannot be loaded.
     *
     * @param directory the installation folder accepted by {@link CascStorage#open}
     * @param compute   the compute lane that inflates the chunks of large storage files in parallel
     * @return the created {@link ScrInstallation} instance
     * @throws IOException if the storage cannot be opened or a table cannot be loaded
     */
    public static @NotNull ScrInstallation open(@NotNull Path directory, @NotNull ComputeLane compute) throws IOException {
        CascStorage storage = CascStorage.open(directory, compute);

        try {
            return new ScrInstallation(directory, storage, GameData.load(storage));
        } catch (IOException | RuntimeException | Error exception) {
            try {
                storage.close();
            } catch (RuntimeException | Error closeFailure) {
                exception.addSuppressed(closeFailure);
            }

            throw exception;
        }
    }


    private final @NotNull Path directory;

    private final @NotNull CascStorage storage;
    private final @NotNull GameData gameData;
    private final @NotNull ScrResourceProvider resources;

    private boolean closed;

    private ScrInstallation(@NotNull Path directory, @NotNull CascStorage storage, @NotNull GameData gameData) {
        this.directory = directory;

        this.storage   = storage;
        this.gameData  = gameData;
        this.resources = ScrResourceProvider.borrow(storage, gameData.getAddedGraphics());

        this.closed = false;
    }

    /**
     * @return the installation folder
     */
    public @NotNull Path getDirectory() {
        return this.directory;
    }

    /**
     * @return the build version of the installation, for example {@code "1.23.10.13515"}
     */
    public @NotNull String getBuildVersion() {
        return this.storage.getBuildVersion();
    }

    /**
     * @return the game data of the installation; every game copies its DATs ({@link GameData#createGameCopy})
     */
    public @NotNull GameData getGameData() {
        return this.gameData;
    }

    /**
     * @return the resource provider of the installation, open until the installation is closed
     */
    public @NotNull ScrResourceProvider getResources() {
        return this.resources;
    }


    /**
     * Closes this resource, relinquishing any underlying resources.
     * This method is invoked automatically on objects managed by the
     * {@code try}-with-resources statement.
     *
     * @apiNote While this interface method is declared to throw {@code
     *         Exception}, implementers are <em>strongly</em> encouraged to
     *         declare concrete implementations of the {@code close} method to
     *         throw more specific exceptions, or to throw no exception at all
     *         if the close operation cannot fail.
     *
     *         <p>
     *         Cases where the close operation may fail require careful
     *         attention by implementers. It is strongly advised to relinquish
     *         the underlying resources and to internally <em>mark</em> the
     *         resource as closed, prior to throwing the exception. The {@code
     *         close} method is unlikely to be invoked more than once and so
     *         this ensures that the resources are released in a timely manner.
     *         Furthermore it reduces problems that could arise when the resource
     *         wraps, or is wrapped, by another resource.
     *
     *         <p>
     *         <em>Implementers of this interface are also strongly advised
     *         to not have the {@code close} method throw {@link
     *         InterruptedException}.</em>
     *         <p>
     *         This exception interacts with a thread's interrupted status,
     *         and runtime misbehavior is likely to occur if an {@code
     *         InterruptedException} is {@linkplain Throwable#addSuppressed
     *         suppressed}.
     *         <p>
     *         More generally, if it would cause problems for an
     *         exception to be suppressed, the {@code AutoCloseable.close}
     *         method should not throw it.
     *
     *         <p>
     *         Note that unlike the {@link Closeable#close close}
     *         method of {@link Closeable}, this {@code close} method
     *         is <em>not</em> required to be idempotent.  In other words,
     *         calling this {@code close} method more than once may have some
     *         visible side effect, unlike {@code Closeable.close} which is
     *         required to have no effect if called more than once.
     *         <p>
     *         However, implementers of this interface are strongly encouraged
     *         to make their {@code close} methods idempotent.
     * @implSpec Closes the game data and its storage; a second call does nothing.
     */
    @Override
    public synchronized void close() {
        if (this.closed) {
            return;
        }

        this.closed = true;
        this.gameData.close();
    }
}
