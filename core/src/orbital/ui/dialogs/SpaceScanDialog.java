package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.Element;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.world.blocks.logic.LogicBlock;
import orbital.world.blocks.logic.SpaceScan;

import static orbital.Vars.*;

/**
 * Full-quality space scan screen of the micro-processor (see docs/ESCANEAMENTO_ESPACIAL.md).
 * Matrix-green terminal: sketchy wireframe of the current planet, signal wait/send choice,
 * and the revealed sector with data read from the game ({@link SpaceScan#report}) + player.
 * Closing the dialog never stops the scan: the state lives in the processor build and keeps
 * ticking in the background (and on the logic monitor).
 */
public class SpaceScanDialog extends BaseDialog{
    public static final Color green = Color.valueOf("00ff41");

    protected final LogicBlock.LogicBuild build;
    protected Table buttons;
    protected @Nullable Button scanButton;
    /** The report reads sector data; rebuilt when the result changes and once a second (players come and go). */
    protected String report = "";
    protected int reportFor = -1;
    protected long reportAt;

    public SpaceScanDialog(LogicBlock.LogicBuild build){
        super("@scan.title");
        this.build = build;
        addCloseButton();

        cont.background(Tex.button);
        cont.margin(18f);

        Table root = new Table();
        //the revealed data adds several lines: scroll instead of overflowing short screens
        ScrollPane pane = new ScrollPane(root);
        pane.setFadeScrollBars(false);
        cont.add(pane).grow();

        //the sketch and progress bar share one width, capped by the screen: the fixed 340x260
        //art overflowed short landscape screens (the whole column is ~470 units tall)
        float sketchW = Math.min(340f, Core.graphics.getWidth() / Scl.scl(1f) - 72f);
        float sketchH = Math.min(260f, Core.graphics.getHeight() / Scl.scl(1f) * 0.34f);

        //requirements checklist: this feature needs the micro-processor AND a built logic monitor
        root.label(() -> "[#00ff41]" + Core.bundle.get("scan.micro.ok") + "[]").left().row();
        root.label(() -> build.hasLogicMonitor()
            ? "[#00ff41]" + Core.bundle.get("scan.monitor.ok") + "[]"
            : "[#ff5252]" + Core.bundle.get("scan.monitor.missing") + "[]\n[#ff5252]" + Core.bundle.get("scan.monitor.howto") + "[]")
            .left().wrap().width(sketchW).row();

        //wireframe planet nobody filled in: strokes only, sketchy double outline
        root.add(new PlanetSketch()).size(sketchW, sketchH).padTop(10f).row();

        //state messages
        root.label(() -> {
            if(build.scanning()){
                return "[#00ff41]" + Core.bundle.get("scan.waiting") + "[]\n[#00ff41]" + Core.bundle.get("scan.question") + "[]";
            }else if(build.scanDone()){
                long now = System.currentTimeMillis();
                if(reportFor != build.scanTargetSectorId || now - reportAt >= 1000L){
                    report = SpaceScan.report(build.scanTargetSectorId, build.scanTargetPlayer);
                    reportFor = build.scanTargetSectorId;
                    reportAt = now;
                }
                return "[#00ff41]" + Core.bundle.get("scan.done") + "[]\n" + report;
            }
            return "[#00ff41]" + Core.bundle.get("scan.ready") + "[]";
        }).padTop(8f).wrap().width(sketchW).row();

        //progress bar + remaining time
        root.add(new ProgressSketch()).width(sketchW).height(16f).padTop(8f).row();
        root.label(() -> {
            if(!build.scanning()) return "";
            long end = build.scanStartMillis + LogicBlock.scanDurationMillis;
            if(build.scanBoostMillis > 0) end = Math.min(end, build.scanBoostMillis + LogicBlock.scanBoostMillis);
            long remainMs = Math.max(0, end - System.currentTimeMillis());
            long secs = remainMs / 1000;
            return "[#00ff41]" + Core.bundle.format("scan.remaining", secs / 60 + (secs % 60 < 10 ? ":0" : ":") + secs % 60) + "[]";
        }).row();

        buttons = new Table();
        root.add(buttons).padTop(10f).row();
        rebuildButtons();

        cont.update(() -> {
            build.finishScanIfDone();
            refreshButtons();
        });
    }

    protected void rebuildButtons(){
        buttons.clearChildren();
        scanButton = null;
        if(build.scanning()){
            buttons.button("@scan.wait", () -> hide()).width(160f).height(44f).padRight(8f);
            buttons.button("@scan.send", () -> build.configure(false)).width(180f).height(44f);
        }else if(build.scanDone()){
            Sector target = SpaceScan.target(build.scanTargetSectorId);
            buttons.button("@scan.again", this::start).width(220f).height(44f);
            if(target != null){
                buttons.button("@scan.showmap", Icon.map, () -> {
                    hide();
                    ui.planet.show();
                    ui.planet.lookAt(target);
                    ui.planet.selectSector(target);
                }).width(220f).height(44f).padLeft(8f);
            }
        }else{
            scanButton = buttons.button("@scan.button", this::start).width(260f).height(48f).get();
        }
    }

    /** Starts a scan through the building config (synced in multiplayer), or says what is missing. */
    protected void start(){
        if(!build.hasLogicMonitor()){
            ui.showInfo("@scan.monitor.needed");
            return;
        }
        build.configure(true);
        rebuildButtons();
    }

    protected int buttonMode = -1;

    protected void refreshButtons(){
        int mode = build.scanning() ? 1 : build.scanDone() ? 4 + build.scanTargetSectorId : 0;
        if(mode != buttonMode){
            buttonMode = mode;
            rebuildButtons();
        }
    }

    /** The current planet drawn with strokes only: outline, graticule, terminator and sector dots. */
    class PlanetSketch extends Element{
        void ellipse(float cx, float cy, float rx, float ry){
            int segs = 48;
            float px = cx + rx, py = cy;
            for(int i = 1; i <= segs; i++){
                float a = (float)i / segs * Mathf.PI * 2f;
                float nx = cx + Mathf.cos(a) * rx, ny = cy + Mathf.sin(a) * ry;
                Lines.line(px, py, nx, ny);
                px = nx; py = ny;
            }
        }

        @Override
        public void draw(){
            float cx = x + width / 2f, cy = y + height / 2f;
            float r = Math.min(width, height) / 2f - 14f;
            float progress = build.scanProgress();
            boolean done = build.scanDone();

            Draw.color(green);
            //sketchy double outline: main stroke plus a faint offset pass, like a hand drawing
            Lines.stroke(2f);
            Draw.color(green, 0.95f);
            Lines.circle(cx, cy, r);
            Lines.stroke(1f);
            Draw.color(green, 0.4f);
            Lines.circle(cx + 2f, cy - 1.5f, r - 1f);
            Draw.color(green, 0.85f);

            //graticule: latitude and longitude ellipses
            Lines.stroke(1.2f);
            for(float lat : new float[]{-0.55f, -0.28f, 0f, 0.28f, 0.55f}){
                float rx = r * Mathf.sqrt(1f - lat * lat);
                ellipse(cx, cy + lat * r, rx, r * 0.18f);
            }
            for(float lon : new float[]{-0.6f, -0.3f, 0f, 0.3f, 0.6f}){
                ellipse(cx + lon * r * 0.4f, cy, r * Math.abs(lon) * 0.9f + 4f, r);
            }
            //terminator: the day/night edge as an offset ellipse arc
            Lines.stroke(2f);
            ellipse(cx + r * 0.35f, cy, r * 0.45f, r);

            //sector dots, scattered deterministically inside the disc
            Planet planet = state.getPlanet();
            if(planet != null){
                for(Sector sector : planet.sectors){
                    int id = sector.id;
                    float ang = id * 2.39996f;
                    float rad = r * 0.9f * Mathf.sqrt(((id * 37) % 97) / 97f);
                    float sx = cx + Mathf.cos(ang) * rad, sy = cy + Mathf.sin(ang) * rad;
                    boolean revealed = done && sector.id == build.scanTargetSectorId;
                    Draw.color(green, revealed ? 0.7f + 0.3f * Mathf.absin(Time.globalTime, 8f, 1f) : 0.55f);
                    Fill.circle(sx, sy, revealed ? 5f : 2.5f);
                }
            }

            //scan sweep while receiving, plus expanding rings
            if(build.scanning()){
                Draw.color(green, 0.9f);
                Lines.stroke(2f);
                float a = progress * Mathf.PI * 2f;
                Lines.line(cx, cy, cx + Mathf.cos(a) * r, cy + Mathf.sin(a) * r);
                float ring = (Time.globalTime / 90f) % 1f;
                Draw.color(green, (1f - ring) * 0.5f);
                Lines.circle(cx, cy, r * ring);
            }
            Draw.reset();
        }
    }

    /** Thin progress bar in terminal green. */
    class ProgressSketch extends Element{
        @Override
        public void draw(){
            float p = build.scanProgress();
            Draw.color(Color.valueOf("003b00"));
            Fill.crect(x, y, width, height);
            Draw.color(green);
            Fill.crect(x, y, width * p, height);
            Lines.stroke(1f);
            Draw.color(green);
            Lines.rect(x, y, width, height);
            Draw.reset();
        }
    }
}
