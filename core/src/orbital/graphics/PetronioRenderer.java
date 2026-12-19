package orbital.graphics;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.math.geom.*;
import arc.struct.*;
import arc.util.*;
import orbital.engine.world.OreReserves;
import orbital.game.BattleRoyaleMode;
import orbital.type.OreTier;
import orbital.world.*;
import orbital.world.blocks.environment.PetronioOreBlock;

import static orbital.Vars.*;

/**
 * Per-frame markers for expedition petronio deposits, copied from how dropped modules blink in
 * multiplayer ({@link LootRenderer}): a pulsing additive border in the variant colour on a high
 * layer, plus the "Yellow T3" label when the player's unit stands near a deposit.
 *
 * <p>This cannot live in the ore's drawBase: floor tiles are baked into the chunk cache, so a
 * time-based alpha there would freeze at bake time instead of blinking.</p>
 */
public final class PetronioRenderer{
    /** Slower breath than {@link LootRenderer}'s drop pulse: a whole disc pulsing at the drops' rate reads as fast flicker. */
    private static final float pulseSpeed = 0.03f;
    private static final float labelRange = 48f;

    private static final Seq<Tile> deposits = new Seq<>();
    private static @Nullable Object lastTiles;

    private PetronioRenderer(){
    }

    /** Called from the draw trigger; queues borders and labels on their own layers. */
    public static void draw(){
        if(state == null || !state.isGame() || world == null || world.tiles == null || Core.camera == null
            || BattleRoyaleMode.miningDisabled()) return;
        if(world.tiles != lastTiles){
            lastTiles = world.tiles;
            rebuild();
        }
        if(deposits.isEmpty()) return;

        Draw.draw(LootRenderer.markerLayer, PetronioRenderer::drawMarkers);
        //keep labels just above the border; the 3D cargo ship draws above both
        Draw.draw(LootRenderer.markerLayer + 0.5f, PetronioRenderer::drawLabels);
    }

    private static void rebuild(){
        deposits.clear();
        for(Tile tile : world.tiles){
            if(tile.overlay() instanceof PetronioOreBlock) deposits.add(tile);
        }
    }

    private static void drawMarkers(){
        Rect bounds = Core.camera.bounds(Tmp.r1).grow(48f);
        Lines.stroke(1f);

        for(Tile tile : deposits){
            if(!(tile.overlay() instanceof PetronioOreBlock petronio)) continue;
            //never draw over a building: the expedition core spawns on the deposit disc, and an
            //additive border over it makes the core itself look like it is blinking
            if(tile.build != null) continue;
            float x = tile.worldx(), y = tile.worldy();
            if(!bounds.contains(x, y)) continue;

            //one phase for the whole disc: per-tile phases (like the drops' ids) turn a
            //contiguous deposit into a static bright/dim mosaic instead of a blink
            float pulse = 0.6f + 0.4f * Mathf.sin(Time.time * pulseSpeed);
            //border sits just outside the sprite (drawn at 72% of the tile), over the floor
            //margin, so the pulse is visible instead of saturating on top of the chunks
            float half = tilesize * 0.88f / 2f;
            float size = half * 2f;

            Draw.blend(Blending.additive);
            Draw.color(petronio.petronioColor, pulse);
            Lines.stroke(1f);
            Lines.rect(x - half, y - half, size, size);
            Draw.blend();
        }
        Draw.color();
        Lines.stroke(1f);
    }

    private static void drawLabels(){
        if(player == null || player.unit() == null) return;
        Rect bounds = Core.camera.bounds(Tmp.r1).grow(48f);

        //one label on the deposit tile nearest the player, instead of one stacked label per tile
        Tile nearest = null;
        float best = labelRange * labelRange;
        for(Tile tile : deposits){
            if(!(tile.overlay() instanceof PetronioOreBlock)) continue;
            float dist2 = Mathf.dst2(tile.worldx(), tile.worldy(), player.unit().x, player.unit().y);
            if(dist2 < best){
                best = dist2;
                nearest = tile;
            }
        }
        if(nearest == null || !bounds.contains(nearest.worldx(), nearest.worldy())) return;

        PetronioOreBlock petronio = (PetronioOreBlock)nearest.overlay();
        String label = petronio.labelWord + " T" + OreTier.of(OreReserves.remaining(nearest));
        LootRenderer.drawWorldText(label, nearest.worldx(), nearest.worldy() + 30f, LootRenderer.markerLayer + 0.5f, 0.9f);
    }
}
