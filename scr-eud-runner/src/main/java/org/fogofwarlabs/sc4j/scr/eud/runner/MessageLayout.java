package org.fogofwarlabs.sc4j.scr.eud.runner;

import org.fogofwarlabs.sc4j.scr.client.ui.console.ConsoleLayout;
import org.fogofwarlabs.sc4j.scr.client.ui.console.MessageAreaUtils;

import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.fogofwarlabs.sc4j.scr.render.ui.InterfaceFont;
import org.fogofwarlabs.sc4j.scr.render.ui.TrueTypeText;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

import java.util.Locale;

/**
 * The message line layout the client installs ({@code ConsoleView.installMessageLines}): {@code font10} wrapping at the classic interface width
 * less the message margins ({@link MessageAreaUtils#createTextLayout}), measured without an OpenGL context.
 */
final class MessageLayout implements AutoCloseable {
    /**
     * The message area width of the classic console: the interface width less the left and right margins.
     */
    static final int WRAP_WIDTH = ConsoleLayout.INTERFACE_WIDTH - 2 * MessageAreaUtils.MARGIN;

    private static final @NotNull String NORMAL_FONT = "font10";
    private static final @NotNull String @NotNull [] NON_LATIN_LOCALES = {"ko", "zh", "ja"};

    private final @NotNull TrueTypeText trueType;
    private final @NotNull InterfaceFont font;
    private final @NotNull org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer renderer;
    private final MessageLines.@NotNull TextLayout layout;

    private MessageLayout(@NotNull TrueTypeText trueType, @NotNull InterfaceFont font, org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer renderer) {
        this.renderer = renderer;
        this.font = font;
        this.trueType = trueType;
        this.layout   = MessageAreaUtils.createTextLayout(font, () -> WRAP_WIDTH);
    }

    /**
     * Loads the metrics of the client's normal game font.
     *
     * @param resources the installation's resources
     * @param locale    the client's text locale, for example {@code koKR}
     * @return the layout
     * @throws IOException if a font cannot be read
     */
    static @NotNull MessageLayout load(@NotNull ScrResourceProvider resources, @NotNull String locale) throws IOException {
        var device = new org.fogofwarlabs.sc4j.engine.client.render.image.ImageGraphicsDevice(1, 1);
        var renderer = new org.fogofwarlabs.sc4j.scr.render.ui.InterfaceRenderer(device);
        TrueTypeText trueType = new TrueTypeText(resources, renderer);

        try {
            InterfaceFont font = InterfaceFont.load(resources, renderer, NORMAL_FONT);
            String language = locale.toLowerCase(Locale.ROOT);
            boolean nonLatin = false;

            for (String prefix : NON_LATIN_LOCALES) {
                nonLatin |= language.startsWith(prefix);
            }

            trueType.setLocale(locale);
            font.setTrueType(trueType, TrueTypeText.MEDIUM);
            font.setMode(nonLatin, 1);

            return new MessageLayout(trueType, font, renderer);
        } catch (IOException | RuntimeException exception) {
            trueType.close();
            renderer.close();

            throw exception;
        }
    }

    /**
     * @return the layout to install into the message lines
     */
    MessageLines.@NotNull TextLayout getLayout() {
        return this.layout;
    }

    @Override
    public void close() {
        this.font.close(this.renderer);
        this.trueType.close();
        this.renderer.close();
    }
}
