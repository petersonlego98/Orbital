package orbital.graphics;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.geom.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import arc.util.pooling.*;
import orbital.content.Items;
import orbital.game.BattleRoyaleMode;
import orbital.game.EventType.*;
import orbital.type.*;
import orbital.ui.Fonts;
import orbital.world.*;
import orbital.world.blocks.environment.*;

import static orbital.Vars.*;

/**
 * At maximum camera zoom-out the sector terrain is replaced by a flat map of its ore deposits:
 * one colour per mineral, a darker outline and the mineral name in the middle.
 */
public final class OreMapRenderer{
    /** A contiguous patch of one mineral. */
    public static final class Deposit{
        public final Item item;
        public int minX, minY, maxX, maxY, count;

        Deposit(Item item, int x, int y){
            this.item = item;
            minX = maxX = x;
            minY = maxY = y;
        }

        void add(int x, int y){
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            count++;
        }

        float centerX(){
            return (minX + maxX + 1f) / 2f * tilesize;
        }

        float centerY(){
            return (minY + maxY + 1f) / 2f * tilesize;
        }
    }

    private static final Seq<Deposit> deposits = new Seq<>();
    private static boolean dirty = true;

    static{
        Events.on(WorldLoadEvent.class, e -> markDirty());
        Events.on(TileChangeEvent.class, e -> markDirty());
    }

    private OreMapRenderer(){
    }

    public static void markDirty(){
        dirty = true;
    }

    /** @return whether the camera is at the zoom that fits the whole sector. */
    public static boolean active(){
        return state != null && state.isGame() && !state.isEditor() && renderer != null
            && !BattleRoyaleMode.miningDisabled()
            && renderer.getDisplayScale() <= renderer.minScale() * 1.001f;
    }

    /** Draws the ore map over the terrain. Called at a layer between walls and buildings. */
    public static void draw(){
        if(!active()) return;
        if(dirty) rebuild();

        Rect bounds = Core.camera.bounds(Tmp.r1);
        Draw.color(Color.valueOf("10171b"));
        Fill.crect(bounds.x, bounds.y, bounds.width, bounds.height);

        float stroke = Scl.scl(2f) / Math.max(0.05f, renderer.getDisplayScale());
        Lines.stroke(stroke);
        for(Deposit d : deposits){
            float x = d.minX * tilesize, y = d.minY * tilesize;
            float w = (d.maxX - d.minX + 1f) * tilesize, h = (d.maxY - d.minY + 1f) * tilesize;
            boolean petronio = isPetronio(d.item);
            //petronio variants share the base fill; only the outline carries the variant colour
            Draw.color(petronio ? Items.petronio.color : d.item.color);
            Fill.crect(x, y, w, h);
            Draw.color(petronio ? d.item.color : Tmp.c1.set(d.item.color).mul(0.45f));
            Lines.rect(x + stroke / 2f, y + stroke / 2f, w - stroke, h - stroke);
        }
        Draw.reset();

        //off by default: the names clutter the flat ore colours at max zoom-out (opt-in toggle)
        if(Core.settings.getBool("showorenames", false)) drawLabels();
    }

    private static void drawLabels(){
        float scale = 4f / Math.max(0.05f, renderer.getDisplayScale());
        Font font = Fonts.outline;
        boolean integers = font.usesIntegerPositions();
        font.setUseIntegerPositions(false);
        font.getData().setScale(0.25f / Scl.scl(1f) * scale);

        Seq<Rect> placed = new Seq<>();
        for(Deposit d : deposits){
            GlyphLayout layout = Pools.obtain(GlyphLayout.class, GlyphLayout::new);
            layout.setText(font, d.item.localizedName);
            float w = layout.width + 10f, h = layout.height + 8f;
            Pools.free(layout);

            Rect box = new Rect(d.centerX() - w / 2f, d.centerY() - h / 2f, w, h);
            boolean overlaps = false;
            for(Rect other : placed){
                if(other.overlaps(box)){
                    overlaps = true;
                    break;
                }
            }
            if(overlaps) continue;

            placed.add(box);
            Drawf.text(d.item.localizedName, d.centerX(), d.centerY(), Color.white, scale, Align.center);
        }

        font.getData().setScale(1f);
        font.setUseIntegerPositions(integers);
        Draw.reset();
    }

    /** Rebuilds the contiguous mineral patches from the current world. */
    public static void rebuild(){
        dirty = false;
        deposits.clear();
        if(world == null || world.tiles == null) return;

        int w = world.tiles.width, h = world.tiles.height;
        boolean[] seen = new boolean[w * h];
        IntSeq queue = new IntSeq();

        for(int y = 0; y < h; y++){
            for(int x = 0; x < w; x++){
                int idx = x + y * w;
                if(seen[idx]) continue;
                Item item = oreItem(world.tiles.geti(idx));
                if(item == null) continue;

                seen[idx] = true;
                queue.clear();
                queue.add(idx);
                Deposit dep = new Deposit(item, x, y);

                while(queue.size > 0){
                    int cur = queue.pop();
                    dep.add(cur % w, cur / w);
                    enqueue(cur % w - 1, cur / w, w, h, item, seen, queue);
                    enqueue(cur % w + 1, cur / w, w, h, item, seen, queue);
                    enqueue(cur % w, cur / w - 1, w, h, item, seen, queue);
                    enqueue(cur % w, cur / w + 1, w, h, item, seen, queue);
                }
                deposits.add(dep);
            }
        }
        deposits.sort((a, b) -> Integer.compare(b.count, a.count));
    }

    /** @return the deposits found by the last rebuild, largest first. */
    public static Seq<Deposit> deposits(){
        return deposits;
    }

    private static void enqueue(int x, int y, int w, int h, Item item, boolean[] seen, IntSeq queue){
        if(x < 0 || y < 0 || x >= w || y >= h) return;
        int idx = x + y * w;
        if(seen[idx] || oreItem(world.tiles.geti(idx)) != item) return;
        seen[idx] = true;
        queue.add(idx);
    }

    private static boolean isPetronio(Item item){
        return item == Items.petronioRed || item == Items.petronioGreen || item == Items.petronioYellow;
    }

    private static Item oreItem(Tile tile){
        Block block = tile == null ? null : tile.overlay();
        return block instanceof OreBlock && block.itemDrop != null ? block.itemDrop : null;
    }
}
