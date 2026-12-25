package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.beaconlink.api.community.ChatLineKind;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerPresence;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerStatus;
import org.fogofwarlabs.sc4j.beaconlink.api.community.RecordingCommunitySession;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChannelChat;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChatEntry;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlDefinition;
import org.fogofwarlabs.sc4j.scr.client.extension.RecordingTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatKind;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatSurface;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.glue.GlueScreen;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownChatText;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlType;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Verifies the chat log's rectangle and framed text field in a chat page, that a log keeps listening when the screen it replaced closes, which
 * entries the text presenter shows, and that the logs of one chat share the shown text of each entry.
 */
final class LobbyChatLogTest {
    /**
     * The chat page's rectangle in the lobby dialog (control {@code 1} of {@code gluGameLobby}).
     */
    private static final float PAGE_LEFT = 26;
    private static final float PAGE_TOP = 334;
    private static final float PAGE_WIDTH = 340;
    private static final float PAGE_HEIGHT = 140;
    /**
     * A line height of the input.
     */
    private static final float INPUT_LINE_HEIGHT = 9;
    /**
     * The log's margins ({@code .chatArea{margin-top:3px}}, the last {@code .chatArea{margin-bottom:30px}}) and the input
     * form's ({@code form{margin-bottom:4px}}).
     */
    private static final float LOG_TOP_MARGIN = 3;
    private static final float LOG_BOTTOM_MARGIN = 30;
    private static final float FORM_BOTTOM_MARGIN = 4;
    /**
     * The chat page under the room list ({@code GlobalChatPanel}), its control id and the input's; the log's paddings on that page and its
     * gap above the text field.
     */
    private static final int GLOBAL_PAGE_LEFT = 116;
    private static final int GLOBAL_PAGE_TOP = 330;
    private static final int GLOBAL_PAGE_WIDTH = 362;
    private static final int GLOBAL_PAGE_HEIGHT = 144;
    private static final int PAGE_ID = 25;
    private static final int INPUT_ID = 100;
    private static final float GLOBAL_PADDING_LEFT = 7;
    private static final float GLOBAL_PADDING_TOP = 2;
    private static final float FIELD_GAP = 4;

    private static final int SELF_KEY = 1;
    private static final int ZERATUL_KEY = 2;

    private static @NotNull PlayerPresence createPresence(int key, @NotNull String name) {
        return RecordingCommunitySession.createPresence(key, name, BeaconLinkGlueScenario.MOD_ID, BeaconLinkGlueScenario.MOD_VERSION, true,
                                                        PlayerStatus.AVAILABLE);
    }

    @Test
    void get_bounds_should_span_the_page_width_without_padding() {
        LobbyChatLog.Bounds bounds = LobbyChatLog.getBounds(PAGE_LEFT, PAGE_TOP, PAGE_WIDTH, PAGE_HEIGHT, INPUT_LINE_HEIGHT);

        Assertions.assertEquals(PAGE_LEFT, bounds.getLeft());
        Assertions.assertEquals(PAGE_TOP + LOG_TOP_MARGIN, bounds.getTop());
        Assertions.assertEquals(PAGE_LEFT + PAGE_WIDTH, bounds.getRight());
        Assertions.assertEquals(PAGE_TOP + PAGE_HEIGHT - FORM_BOTTOM_MARGIN - INPUT_LINE_HEIGHT - LOG_BOTTOM_MARGIN, bounds.getBottom());
    }

    @Test
    void get_bounds_of_a_field_page_should_fill_the_page_down_to_the_field() {
        ControlDefinition page = ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.DIALOG), PAGE_ID,
                                                                     GLOBAL_PAGE_LEFT, GLOBAL_PAGE_TOP, GLOBAL_PAGE_WIDTH, GLOBAL_PAGE_HEIGHT,
                                                                     Set.of(), "", List.of());
        ControlDefinition field = LobbyChatLog.createFieldInputDefinition(LobbyChatLog.Page.GLOBAL, page, INPUT_ID);
        LobbyChatLog.Bounds bounds = LobbyChatLog.getBounds(LobbyChatLog.Page.GLOBAL,
                                                            GLOBAL_PAGE_LEFT, GLOBAL_PAGE_TOP, GLOBAL_PAGE_WIDTH, GLOBAL_PAGE_HEIGHT);

        Assertions.assertEquals(GLOBAL_PAGE_LEFT + GLOBAL_PADDING_LEFT, bounds.getLeft());
        Assertions.assertEquals(GLOBAL_PAGE_TOP + LOG_TOP_MARGIN + GLOBAL_PADDING_TOP, bounds.getTop());
        Assertions.assertEquals(GLOBAL_PAGE_LEFT + GLOBAL_PAGE_WIDTH, bounds.getRight());
        Assertions.assertEquals(field.getY() - FIELD_GAP, bounds.getBottom());
    }

    @Test
    void create_field_input_definition_should_build_the_screens_framed_text_field() {
        ControlDefinition page = ScrDialogControlUtils.createControl(ScrControlKinds.of(ScrControlType.DIALOG), PAGE_ID,
                                                                     GLOBAL_PAGE_LEFT, GLOBAL_PAGE_TOP, GLOBAL_PAGE_WIDTH, GLOBAL_PAGE_HEIGHT,
                                                                     Set.of(), "", List.of());
        ControlDefinition field = LobbyChatLog.createFieldInputDefinition(LobbyChatLog.Page.GLOBAL, page, INPUT_ID);

        Assertions.assertEquals(ScrControlType.EDITTEXT, ScrDialogControlUtils.getType(field));
        Assertions.assertTrue(ScrDialogControlUtils.hasFlag(field, GlueScreen.FRAMED_FLAG), "The chat input is the screens' framed text field.");
        Assertions.assertEquals(GlueScreen.FRAMED_CONTROL_HEIGHT, field.getHeight());
    }

    @Test
    void stop_listening_should_keep_the_log_of_the_screen_opened_since() {
        RecordingCommunitySession community = new RecordingCommunitySession(
                RecordingCommunitySession.createPresence(SELF_KEY, "Raynor", BeaconLinkGlueScenario.MOD_ID, BeaconLinkGlueScenario.MOD_VERSION,
                                                         true, PlayerStatus.AVAILABLE)
        );
        ChannelChat chat = new ChannelChat(community, Locale.ENGLISH, ChannelChat.SHARED_CHANNEL);
        ChannelChatTexts texts = new ChannelChatTexts(ScrTextPresenter.UNCHANGED, Locale.ENGLISH);
        LobbyChatLog left = LobbyChatLog.createChatPageLog(LobbyChatLog.Page.CHANNEL);
        LobbyChatLog next = LobbyChatLog.createChatPageLog(LobbyChatLog.Page.GLOBAL);

        chat.open();
        left.listen(chat, texts, null);

        // The next screen opens and listens before the left screen closes.
        next.listen(chat, texts, null);
        left.stopListening(chat);

        int leftLines = left.getLineCount();
        int nextLines = next.getLineCount();

        chat.submit("hello");

        Assertions.assertEquals(leftLines, left.getLineCount());
        Assertions.assertEquals(nextLines + 1, next.getLineCount(), "The open screen shows the sent line at once.");

        next.stopListening(chat);
        chat.submit("gone");

        Assertions.assertEquals(nextLines + 1, next.getLineCount());
    }

    @Test
    void listen_should_present_only_the_lines_emotes_and_whispers_of_other_players() {
        PlayerPresence self = createPresence(SELF_KEY, "Raynor");
        PlayerPresence zeratul = createPresence(ZERATUL_KEY, "Zeratul");
        RecordingCommunitySession community = new RecordingCommunitySession(self);
        ChannelChat chat = new ChannelChat(community, Locale.ENGLISH, ChannelChat.SHARED_CHANNEL);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        LobbyChatLog log = LobbyChatLog.createChatPageLog(LobbyChatLog.Page.CHANNEL);

        community.setChannelSetup(channel -> channel.addMember(zeratul));
        chat.open();
        log.listen(chat, new ChannelChatTexts(presenter, Locale.KOREAN), self.getPlayer());

        RecordingCommunitySession.Channel channel = community.findChannel(ChannelChat.findDefaultChannel(ChannelChat.SHARED_CHANNEL, List.of()));

        Assertions.assertNotNull(channel);

        chat.submit("hello");
        channel.receiveLine(zeratul, ChatLineKind.SAY, "en taro adun");
        channel.receiveLine(zeratul, ChatLineKind.EMOTE, "bows");
        community.receiveWhisper(zeratul, "gg");

        List<RecordingTextPresenter.Chat> chats = presenter.getChats();

        Assertions.assertEquals(List.of("en taro adun", zeratul.getTaggedName() + " bows", "gg"),
                                chats.stream().map(RecordingTextPresenter.Chat::getText).toList(), "The own line and the notices stay as they are.");
        Assertions.assertEquals(List.of(ScrChatKind.SAY, ScrChatKind.EMOTE, ScrChatKind.WHISPER),
                                chats.stream().map(RecordingTextPresenter.Chat::getKind).toList());
        Assertions.assertTrue(chats.stream().allMatch(presented -> presented.getSurface() == ScrChatSurface.CHANNEL));
        Assertions.assertEquals(Locale.KOREAN, chats.getFirst().getTarget());
        Assertions.assertEquals(zeratul.getTaggedName().length(), chats.get(1).getProtectedLength(), "An emote keeps the name it starts with.");
    }

    @Test
    void listen_should_present_each_channel_entry_once_across_logs() {
        PlayerPresence self = createPresence(SELF_KEY, "Raynor");
        PlayerPresence zeratul = createPresence(ZERATUL_KEY, "Zeratul");
        RecordingCommunitySession community = new RecordingCommunitySession(self);
        ChannelChat chat = new ChannelChat(community, Locale.ENGLISH, ChannelChat.SHARED_CHANNEL);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        ChannelChatTexts texts = new ChannelChatTexts(presenter, Locale.KOREAN);
        LobbyChatLog channelLog = LobbyChatLog.createChatPageLog(LobbyChatLog.Page.CHANNEL);
        LobbyChatLog roomListLog = LobbyChatLog.createChatPageLog(LobbyChatLog.Page.GLOBAL);
        List<ChatEntry> entries = new ArrayList<>();

        community.setChannelSetup(channel -> channel.addMember(zeratul));
        chat.open();
        chat.addLog(entries::add, true);
        channelLog.listen(chat, texts, self.getPlayer());

        RecordingCommunitySession.Channel channel = community.findChannel(ChannelChat.findDefaultChannel(ChannelChat.SHARED_CHANNEL, List.of()));

        Assertions.assertNotNull(channel);

        channel.receiveLine(zeratul, ChatLineKind.SAY, "en taro adun");

        ChatEntry entry = entries.getLast();
        ShownChatText shown = texts.find(entry, self.getPlayer());

        presenter.getChats().getFirst().show("praise adun");

        Assertions.assertTrue(shown.update());

        // The next screen's log replays the chat's entries.
        channelLog.stopListening(chat);
        roomListLog.listen(chat, texts, self.getPlayer());

        Assertions.assertEquals(1, presenter.getChats().size(), "The replayed entry is not presented again.");
        Assertions.assertSame(shown, texts.find(entry, self.getPlayer()));
        Assertions.assertEquals("praise adun", texts.find(entry, self.getPlayer()).getText(), "The replayed entry shows its known shown text.");
    }

    @Test
    void listen_should_show_the_original_texts_while_the_presenter_shows_them() {
        PlayerPresence self = createPresence(SELF_KEY, "Raynor");
        PlayerPresence zeratul = createPresence(ZERATUL_KEY, "Zeratul");
        RecordingCommunitySession community = new RecordingCommunitySession(self);
        ChannelChat chat = new ChannelChat(community, Locale.ENGLISH, ChannelChat.SHARED_CHANNEL);
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        ChannelChatTexts texts = new ChannelChatTexts(presenter, Locale.KOREAN);
        LobbyChatLog log = LobbyChatLog.createChatPageLog(LobbyChatLog.Page.CHANNEL);
        List<ChatEntry> entries = new ArrayList<>();

        community.setChannelSetup(channel -> channel.addMember(zeratul));
        chat.open();
        chat.addLog(entries::add, true);
        log.listen(chat, texts, self.getPlayer());

        RecordingCommunitySession.Channel channel = community.findChannel(ChannelChat.findDefaultChannel(ChannelChat.SHARED_CHANNEL, List.of()));

        Assertions.assertNotNull(channel);

        channel.receiveLine(zeratul, ChatLineKind.SAY, "en taro adun");

        ShownChatText shown = texts.find(entries.getLast(), self.getPlayer());

        presenter.getChats().getFirst().show("praise adun");
        shown.update();
        presenter.setOriginalTextsShown(true);

        Assertions.assertEquals("en taro adun", shown.getText());

        presenter.setOriginalTextsShown(false);

        Assertions.assertEquals("praise adun", shown.getText());
    }
}
