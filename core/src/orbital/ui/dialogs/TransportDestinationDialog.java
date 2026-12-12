package orbital.ui.dialogs;

import arc.*;
import arc.func.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.actions.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.*;
import orbital.world.blocks.ConstructBlock.ConstructBuild;
import orbital.world.blocks.distribution.*;
import orbital.world.blocks.liquid.Conduit;

import static orbital.Vars.*;

/**
 * Destination chooser for automatic transport lines: after the first item/liquid transport
 * tile is placed, the player's finished constructions that can receive that transport are
 * listed (nearest first); picking one builds the line from the placed tile to it. A free
 * destination (tap the map) works with nothing to connect to at all.
 *
 * <p>Floating and centred on both form factors: the panel is wide, its rows are tall, and its
 * height grows with the number of constructions up to a scrollable cap.</p>
 */
public class TransportDestinationDialog extends BaseDialog{
    /** Stage backdrop that draws nothing: the opaque game shows through behind the panel. */
    private static final Drawable noPhoto = new Drawable(){
        @Override public void draw(float x, float y, float width, float height){}
        @Override public void draw(float x, float y, float width, float height, float rotX, float rotY, float rotW, float rotH, float rotation){}
        @Override public float getLeftWidth(){ return 0f; }
        @Override public void setLeftWidth(float leftWidth){}
        @Override public float getRightWidth(){ return 0f; }
        @Override public void setRightWidth(float rightWidth){}
        @Override public float getTopHeight(){ return 0f; }
        @Override public void setTopHeight(float topHeight){}
        @Override public float getBottomHeight(){ return 0f; }
        @Override public void setBottomHeight(float bottomHeight){}
        @Override public float getMinWidth(){ return 0f; }
        @Override public void setMinWidth(float minWidth){}
        @Override public float getMinHeight(){ return 0f; }
        @Override public void setMinHeight(float minHeight){}
    };

    private final Table panel;

    public TransportDestinationDialog(int startX, int startY, Block transport, Cons<Building> consumer){
        super("@transport.destination.title");
        //transparent stage (the opaque game shows through around the panel, no poster art);
        //the themed panel below keeps the menu colours. The dialog's own background (the
        //poster art) is emptied - the shared style stays untouched for other dialogs.
        setBackground(noPhoto);
        titleTable.setBackground(null);
        cont.setBackground(null);

        boolean liquid = transport instanceof Conduit || transport instanceof Duct;

        Seq<Building> dests = Seq.with();
        for(Building build : Groups.build){
            if(build.team != player.team() || build.block == null) continue;
            //only constructions already built count as destinations
            if(build instanceof ConstructBuild) continue;
            Block block = build.block;
            //other transport blocks are line material, never a destination
            if(block.category == Category.distribution || block instanceof Conveyor || block instanceof Conduit || block instanceof Duct) continue;
            if(liquid ? !block.hasLiquids : !block.hasItems) continue;
            dests.add(build);
        }
        dests.sort((a, b) -> Float.compare(
            Mathf.dst2(startX, startY, a.tileX(), a.tileY()),
            Mathf.dst2(startX, startY, b.tileX(), b.tileY())));

        Table list = new Table();
        list.top().left();

        //free destination: the line ends wherever the next tap/click lands, connected to
        //nothing - it works with no finished construction to connect to at all
        Table free = destinationRow(Icon.right, Core.bundle.get("transport.destination.free"), () -> {
            consumer.get(null);
            hide();
        });
        list.add(free).growX().height(64f).padBottom(4f).row();

        if(dests.isEmpty()){
            list.add("@none.found").left().pad(8f).row();
        }

        for(Building dest : dests){
            int dist = (int)Mathf.dst(startX, startY, dest.tileX(), dest.tileY());
            String text = dest.block.localizedName + " — " + Core.bundle.format("transport.destination.distance", dist);
            list.add(destinationRow(blockIcon(dest.block), text, () -> {
                consumer.get(dest);
                hide();
            })).growX().height(64f).padBottom(4f).row();
        }

        //one row per construction: the panel grows with the list, capped by a scrollable height
        int rows = 1 + dests.size + (dests.isEmpty() ? 1 : 0);
        float scale = Math.max(0.01f, Scl.scl(1f));
        float width = Math.min(Core.graphics.getWidth() / scale * 0.85f, 620f);
        float height = Math.min(Core.graphics.getHeight() / scale * 0.62f, rows * 68f + 16f);

        ScrollPane pane = new ScrollPane(list, Styles.smallPane);
        pane.setScrollingDisabled(true, false);

        panel = new Table(OrbitalTheme.windowBackdrop());
        panel.margin(6f);
        panel.add(pane).width(width).height(height);
        cont.add(panel).align(Align.center);

        addCloseButton();
        addCloseListener();
    }

    /** The panel scales in gently from its centre, instead of popping in instantly. */
    @Override
    public Dialog show(){
        Dialog result = super.show();
        //empty the full-stage poster backdrop actor: the game shows through, no photo
        Core.scene.root.getChildren().each(child -> {
            if(child != this && child instanceof Table t && t.getBackground() == getStyle().stageBackground) t.setBackground(noPhoto);
        });
        panel.setOrigin(Align.center);
        panel.setScale(0.85f);
        panel.addAction(Actions.scaleTo(1f, 1f, 0.25f, Interp.swingOut));
        return result;
    }

    /** One tall destination row: a real button (reliable clicks inside the scroll pane). */
    private TextButton destinationRow(Drawable icon, String text, Runnable clicked){
        TextButton entry = new TextButton("", Styles.defaultt);
        entry.image(icon).size(44f).pad(6f);
        Label label = entry.add(text).style(Styles.outlineLabel).left().growX().wrap().labelAlign(Align.left).get();
        label.setFontScale(1.15f);
        entry.clicked(clicked);
        return entry;
    }

    private static Drawable blockIcon(Block block){
        if(block.uiIcon != null && block.uiIcon.found()) return new TextureRegionDrawable(block.uiIcon);
        if(block.fullIcon != null && block.fullIcon.found()) return new TextureRegionDrawable(block.fullIcon);
        return Icon.distribution;
    }
}
