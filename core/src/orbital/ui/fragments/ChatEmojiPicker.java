package orbital.ui.fragments;

import arc.math.Mathf;
import arc.scene.style.TextureRegionDrawable;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.TextField;
import arc.scene.ui.layout.Table;
import orbital.net.FriendsChat;
import orbital.ui.*;

final class ChatEmojiPicker{
    private ChatEmojiPicker(){}

    static ScrollPane create(TextField chatField, float width){
        Table picker = new Table();
        int[] codePoints = Friends.emojiCodePoints();
        boolean pictures = codePoints.length > 0 && EmojiAtlas.region(codePoints[0]) != null;
        int columns = pictures ? Math.max(4, (int)((width - 16f) / 36f)) : 3, added = 0;
        for(int cp : codePoints){
            String emoji = new String(Character.toChars(cp));
            var region = pictures ? EmojiAtlas.region(cp) : null;
            if(region != null){
                picker.button(new TextureRegionDrawable(region), Styles.cleari, 24f, () -> insertEmoji(chatField, emoji)).size(34f).pad(1f);
            }else{
                //no atlas picture: the shortcode is the button
                picker.button(Friends.emojiFallback(cp), Styles.defaultt, () -> insertEmoji(chatField, emoji)).height(30f).growX().pad(1f);
            }
            if(++added % columns == 0) picker.row();
        }
        ScrollPane pane = new ScrollPane(picker, Styles.smallPane);
        pane.setScrollingDisabledX(true);
        pane.setFadeScrollBars(false);
        pane.setOverscroll(false, false);
        return pane;
    }

    /** Inserts an emoji at the cursor of a chat field (the field itself shows it as blanks: the bitmap font has no emoji). */
    private static void insertEmoji(TextField field, String emoji){
        String text = field.getText();
        if(text.length() + emoji.length() > FriendsChat.maxMessageChars) return;
        int cursor = Mathf.clamp(field.getCursorPosition(), 0, text.length());
        if(cursor > 0 && cursor < text.length() && Character.isSurrogatePair(text.charAt(cursor - 1), text.charAt(cursor))) cursor++;
        field.setText(text.substring(0, cursor) + emoji + text.substring(cursor));
        field.setCursorPosition(cursor + emoji.length());
    }
}
