import arc.Core;
import arc.graphics.Texture;
import arc.graphics.g2d.*;
import arc.util.Time;
import orbital.entities.abilities.ForceFieldAbility;
import orbital.gen.Unit;
import orbital.graphics.*;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the game's actual mesh builders and records coordinates without needing OpenGL. */
final class ShieldDrawProbe extends Batch implements AutoCloseable{
    private final Batch previous = Core.batch;
    private final TextureAtlas atlas = Core.atlas;
    private final float time = Time.time;
    private final List<Float> geometry = new ArrayList<>();

    ShieldDrawProbe(){
        Core.batch = this;
        Core.atlas = new TextureAtlas(){
            final AtlasRegion pixel = new AtlasRegion();
            {
                pixel.texture = new Texture(){};
                pixel.width = pixel.height = 1;
            }
            @Override public AtlasRegion white(){ return pixel; }
            @Override public AtlasRegion find(String name){ return pixel; }
        };
    }

    List<Float> frame(ForceFieldAbility field, Unit unit, float tick, boolean impactsOnly){
        geometry.clear();
        Time.time = tick;
        float z = Draw.z(), width = Lines.getStroke();
        if(!impactsOnly) field.draw(unit);
        ShieldImpactDraw.draw(field, unit);
        assertEquals(z, Draw.z());
        assertEquals(width, Lines.getStroke());
        assertFalse(geometry.isEmpty());
        return List.copyOf(geometry);
    }

    private void record(float value){
        assertTrue(Float.isFinite(value));
        geometry.add(value);
    }

    @Override
    protected void draw(Texture texture, float[] vertices, int offset, int count){
        for(int i = offset; i < offset + count; i += SpriteBatch.VERTEX_SIZE){
            record(vertices[i]);
            record(vertices[i + 1]);
        }
    }

    @Override
    protected void draw(TextureRegion region, float x, float y, float ox, float oy, float w, float h, float angle){
        record(x);
        record(y);
        record(w);
        record(h);
        record(angle);
    }

    @Override protected void flush(){}

    @Override
    public void close(){
        Core.batch = previous;
        Core.atlas = atlas;
        Time.time = time;
    }
}
