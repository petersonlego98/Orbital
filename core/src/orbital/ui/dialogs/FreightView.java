package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.ui.layout.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.graphics.g3d.*;
import orbital.type.*;
import orbital.ui.*;
import static orbital.Vars.*;

/** Follows a cargo ship from pad to pad, in step with the real delivery. */
final class FreightView extends BaseDialog{
    /** Seconds the landed ship stays on screen after the delivery. */
    private static final float linger = 3.5f;

    private final VoyageScene scene = new VoyageScene();
    private float after;

    FreightView(Sector source, Sector to, FreightTrip trip){
        super("");
        clearChildren();
        shouldPause = false;
        float total = (trip.arrival - trip.departure) / 1000f;
        scene.set(source.planet, source, to.planet, to);

        Table overlay = new Table();
        overlay.top().table(Styles.black5, t -> t.label(() -> source.info.freight == trip ? FreightStatus.describe(source, trip) : "[accent]" + Core.bundle.get("voyage.delivered")).pad(10f)).padTop(14f).row();
        overlay.add().grow().row();
        overlay.add(new Route(source, to, () -> trip.progress(System.currentTimeMillis()))).growX().height(60f).pad(0f, 24f, 6f, 24f).row();
        overlay.button("@back", Icon.left, this::hide).size(200f, 54f).pad(12f);
        stack(new Element(){
            @Override public void draw(){
                scene.renderAt((System.currentTimeMillis() - trip.departure) / 1000f, total, Core.graphics.getDeltaTime());
            }
        }, overlay).grow();
        addCloseListener();
        hidden(scene::dispose);
        update(() -> {
            if(source.info.freight != trip) after += Core.graphics.getDeltaTime();
            if(after > linger || state.isMenu()) hide();
        });
    }

    /** Line between the two sectors with the ship on it. */
    static final class Route extends Element{
        private final String from, to;
        private final arc.func.Floatp progress;

        Route(Sector from, Sector to, arc.func.Floatp progress){
            this.from = from.planet.localizedName + " #" + from.id;
            this.to = to.planet.localizedName + " #" + to.id;
            this.progress = progress;
            touchable = arc.scene.event.Touchable.disabled;
        }

        @Override public void draw(){
            float f = Mathf.clamp(progress.get()), line = y + height * 0.28f, at = Mathf.lerp(x, x + width, f), s = Scl.scl(1f);
            Draw.color(0f, 0f, 0f, 0.45f * parentAlpha);
            Fill.crect(x - 6f * s, line - 3f * s, width + 12f * s, 6f * s);
            Draw.color(Color.white, 0.28f * parentAlpha);
            Fill.crect(x, line - s, width, 2f * s);
            Draw.color(Pal.accent, parentAlpha);
            Fill.crect(x, line - 1.5f * s, at - x, 3f * s);
            Fill.circle(x, line, 5f * s);
            Draw.color(f >= 1f ? Pal.accent : Color.lightGray, parentAlpha);
            Fill.circle(x + width, line, 5f * s);
            Draw.color(Pal.accent, 0.35f * parentAlpha);
            Fill.circle(at, line, (10f + Mathf.absin(5f, 2f)) * s);
            Draw.color(Color.white, parentAlpha);
            Fill.square(at, line, 5f * s, 45f);
            Draw.reset();
            Fonts.outline.draw(from, x, y + height, Color.white, 1f, false, arc.util.Align.topLeft);
            Fonts.outline.draw(to, x + width, y + height, Color.white, 1f, false, arc.util.Align.topRight);
        }
    }
}
