package orbital.world.blocks.logic;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.graphics.gl.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import arc.util.io.*;
import arc.util.pooling.*;
import orbital.*;
import orbital.audio.*;
import orbital.annotations.Annotations.*;
import orbital.ctype.*;
import orbital.game.EventType.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.logic.*;
import orbital.type.Sector;
import orbital.ui.*;
import orbital.world.*;
import orbital.world.meta.*;

public class LogicDisplay extends Block{
    public static final byte
        commandClear = 0,
        commandColor = 1,
        //virtual command, unpacked in instruction
        commandColorPack = 2,
        commandStroke = 3,
        commandLine = 4,
        commandRect = 5,
        commandLineRect = 6,
        commandPoly = 7,
        commandLinePoly = 8,
        commandTriangle = 9,
        commandImage = 10,
        //note that this command actually only draws 1 character, unpacked in instruction
        commandPrint = 11,

        commandTranslate = 12,
        commandScale = 13,
        commandRotate = 14,
        commandResetTransform = 15
    ;

    public static final Seq<LogicDisplayBuild> displays = new Seq<>(false);
    /** Terminal green of the simplified space-scan overlay. */
    public static final Color scanGreen = Color.valueOf("00ff41");
    /** Blue of the offline status shown when no other player is connected. */
    public static final Color scanOfflineBlue = Color.valueOf("35c4ff");

    /** @return how many players besides the local one are currently connected. */
    public static int onlinePlayerCount(){
        int count = 0;
        for(Player player : Groups.player){
            if(!player.isLocal()) count++;
        }
        return count;
    }

    /** Border/text color of the monitor status: green while anyone else is online, blue when alone. */
    public static Color onlineStatusColor(int otherPlayers){
        return otherPlayers > 0 ? scanGreen : scanOfflineBlue;
    }
    /** When the content type of a draw command is this number, it counts as a display. */
    public static final int displayDrawType = 30;

    public static final float scaleStep = 0.05f;

    public int maxSides = 25;

    public int displaySize = 64;
    public float scaleFactor = 1f;
    public Color backgroundColor = Pal.darkerMetal;
    /** The large logic display alone carries the music player (see orbital.audio.MonitorMusic). */
    public boolean musicPlayer;

    static{
        Events.on(ResetEvent.class, e -> displays.clear());
    }

    public LogicDisplay(String name){
        super(name);
        update = true;
        solid = true;
        canOverdrive = false;
        group = BlockGroup.logic;
        drawDisabled = false;
        envEnabled = Env.any;
        //tapping the monitor opens its simplified scan menu, also once it is at the maximum level
        configurable = true;
    }

    @Override
    public void setStats(){
        super.setStats();

        stats.add(Stat.displaySize, "@x@", displaySize, displaySize);
    }

    @Override
    public void init(){
        super.init();

        clipSize = Math.max(clipSize, scaleFactor * Draw.scl * displaySize);
    }

    public class LogicDisplayBuild extends Building implements LDrawable{
        //The root display (bottom left corner of display for tileable displays)
        public LogicDisplayBuild rootDisplay = this;
        public @Nullable FrameBuffer buffer;
        public float color = Color.whiteFloatBits;
        public float stroke = 1f;
        public LongQueue commands = new LongQueue(256);
        public @Nullable Mat transform;
        public long operations;
        public int index = -1;
        public boolean processing = false;
        //simplified space-scan overlay cache (see docs/ESCANEAMENTO_ESPACIAL.md)
        public @Nullable LogicBlock.LogicBuild cachedScanner;
        public int scanCheck;
        public int cachedOnline;

        @Override
        public void draw(){
            super.draw();

            //don't even bother processing anything when displays are off.
            if(!Vars.renderer.drawDisplays) return;

            Draw.draw(Draw.z(), this::ensureBuffer);
            processCommands();

            Draw.blend(Blending.disabled);
            Draw.draw(Draw.z(), () -> {
                if(buffer != null){
                    Draw.rect(Draw.wrap(buffer.getTexture()), x, y, buffer.getWidth() * scaleFactor * Draw.scl, -buffer.getHeight() * scaleFactor * Draw.scl);
                }
            });
            Draw.blend();

            //monitor status on the screen itself: online count in green, plain offline in blue;
            //the scan progress bar stays at the bottom while a scan runs on this team
            if(buffer != null){
                if((scanCheck++ % 30) == 0){
                    cachedScanner = LogicBlock.findScanner(team);
                    cachedOnline = onlinePlayerCount();
                }
                float w = buffer.getWidth() * scaleFactor * Draw.scl, h = buffer.getHeight() * scaleFactor * Draw.scl;
                Color statusColor = onlineStatusColor(cachedOnline);
                Draw.color(statusColor);
                Lines.stroke(2f);
                Lines.rect(x - w / 2f, y - h / 2f, w, h);

                MonitorMusic player = Vars.control.sound.monitor;
                if(musicPlayer){
                    //the large monitor is a music screen: its player replaces the status text.
                    //The frame color still carries the online/offline status.
                    drawPlayer(w, h, statusColor);
                    Draw.color(statusColor);
                }

                var scanner = cachedScanner;
                //the large monitor's screen belongs to the player: its blue scan bar would leak over it
                if(!musicPlayer && scanner != null && scanner.isValid()){
                    Fill.rect(x - w / 2f + 2f, y - h / 2f + 2f, (w - 4f) * scanner.scanProgress(), 5f);
                }

                if(!musicPlayer){
                    //status text centered over the lower third of the screen
                    String status = cachedOnline > 0
                        ? Core.bundle.format("scan.monitor.online", cachedOnline)
                        : Core.bundle.get("scan.monitor.offline");
                    Font font = Fonts.outline;
                    boolean ints = font.usesIntegerPositions();
                    font.getData().setScale(0.3f);
                    font.setUseIntegerPositions(false);
                    font.setColor(statusColor);
                    font.draw(status, x - w / 2f, y - h / 2f + h * 0.3f, w, Align.center, false);
                    font.getData().setScale(1f);
                    font.setUseIntegerPositions(ints);
                }
                Draw.color();
            }
        }

        /** The music player on the large monitor's screen: title, equalizer, progress bar and time. */
        protected void drawPlayer(float w, float h, Color accent){
            MonitorMusic player = Vars.control.sound.monitor;
            float left = x - w / 2f, bottom = y - h / 2f, top = y + h / 2f;

            //dark backdrop so the player reads over whatever the logic drew on the screen
            Draw.color(0f, 0f, 0f, 0.78f);
            Fill.rect(x, y, w, h);

            if(player.loading()){
                drawMonitorText(Core.bundle.get("monitor.music.loading"), left, y + h * 0.02f, w, 0.24f, accent);
                return;
            }

            //track title along the top; the player stays on screen even with no track selected
            String title = player.active() ? player.title() : Core.bundle.get("monitor.music.none");
            drawMonitorTitle(title, left, top - h * 0.07f, w, 0.3f, accent);

            //equalizer: the bars dance while the track plays and stand still while it is paused
            int bars = 7;
            float barW = w * 0.055f, gap = w * 0.04f;
            float total = bars * barW + (bars - 1) * gap;
            float startX = x - total / 2f + barW / 2f;
            float midY = y + h * 0.04f, maxH = h * 0.22f;
            Draw.color(accent);
            for(int i = 0; i < bars; i++){
                float level = player.playing()
                    ? 0.35f + 0.65f * Mathf.absin(Time.time * (1.6f + i * 0.37f) + i * 1.7f, 1f, 1f)
                    : 0.25f + 0.1f * (i % 2);
                Fill.rect(startX + i * (barW + gap), midY, barW, Math.max(barW, maxH * level));
            }

            //progress bar and time
            float progW = w * 0.78f, progH = Math.max(2f, h * 0.045f), progY = bottom + h * 0.26f;
            Draw.color(1f, 1f, 1f, 0.22f);
            Fill.rect(x, progY, progW, progH);
            float fill = progW * player.progress();
            if(fill > 0.001f){
                Draw.color(accent);
                Fill.rect(x - progW / 2f + fill / 2f, progY, Math.max(fill, progH * 0.6f), progH);
            }

            String time = orbital.core.UI.formatTime(player.position() * 60f) + " / " + orbital.core.UI.formatTime(player.length() * 60f);
            drawMonitorText(time, left, bottom + h * 0.21f, w, 0.22f, Color.white);
        }

        /** One line of text on the monitor screen, in world units. */
        protected void drawMonitorText(String text, float left, float top, float width, float scale, Color color){
            Font font = Fonts.outline;
            boolean ints = font.usesIntegerPositions();
            font.getData().setScale(scale);
            font.setUseIntegerPositions(false);
            font.setColor(color);
            font.draw(text, left, top, width, Align.center, false);
            font.getData().setScale(1f);
            font.setUseIntegerPositions(ints);
        }

        /** Title of the player, shrunk or ellipsized so imported file names never leak off the screen. */
        protected void drawMonitorTitle(String text, float left, float top, float width, float scale, Color color){
            Font font = Fonts.outline;
            boolean ints = font.usesIntegerPositions();
            font.setUseIntegerPositions(false);
            font.setColor(color);

            GlyphLayout lay = Pools.obtain(GlyphLayout.class, GlyphLayout::new);
            float max = width * 0.94f;
            float scl = scale;
            font.getData().setScale(scl);
            lay.setText(font, text);

            if(lay.width > max){
                scl = Math.max(scale * max / lay.width, scale * 0.45f);
                font.getData().setScale(scl);
                lay.setText(font, text);

                if(lay.width > max){
                    String cut = text;
                    while(cut.length() > 1){
                        cut = cut.substring(0, cut.length() - 1);
                        lay.setText(font, cut + "...");
                        if(lay.width <= max) break;
                    }
                    text = cut + "...";
                }
            }

            font.draw(text, left, top, width, Align.center, false);
            font.getData().setScale(1f);
            font.setUseIntegerPositions(ints);
            Pools.free(lay);
        }

        @Override
        public double sense(LAccess sensor){
            return switch(sensor){
                case displayWidth, displayHeight -> displaySize;
                case bufferSize -> rootDisplay.commands.size;
                case operations -> rootDisplay.operations;
                default -> super.sense(sensor);
            };
        }

        @Override
        public boolean drawable(LExecutor exec){
            return isValid() && (exec.privileged || (team == exec.team && !privileged));
        }

        //simplified monitor menu: online status first, scan state as the second line
        @Override
        public void buildConfiguration(Table table){
            table.label(() -> {
                int online = onlinePlayerCount();
                String status = online > 0
                    ? Core.bundle.format("scan.monitor.online", online)
                    : Core.bundle.get("scan.monitor.offline");
                //the large monitor is a music screen: it shows only the status, no scan progress line
                if(musicPlayer) return status;
                var scanner = LogicBlock.findScanner(team);
                if(scanner == null) return status + "\n" + Core.bundle.get("scan.monitor.idle");
                if(!scanner.scanDone()) return status + "\n" + Core.bundle.format("scan.monitor.scanning", (int)(scanner.scanProgress() * 100));
                Sector target = SpaceScan.target(scanner.scanTargetSectorId);
                if(target == null) return status + "\n" + Core.bundle.get("scan.result.notarget");
                return status + "\n" + Core.bundle.format("scan.monitor.done", target.name(), SpaceScan.playerLine(scanner.scanTargetPlayer));
            }).update(l -> l.setColor(onlineStatusColor(onlinePlayerCount())));

            if(musicPlayer){
                table.row();
                buildMusicPlayer(table);
            }
        }

        /** Player panel of the large monitor: track title, transport controls and progress. */
        protected void buildMusicPlayer(Table table){
            MonitorMusic player = Vars.control.sound.monitor;

            table.table(Styles.grayPanel, panel -> {
                panel.margin(10f);

                panel.table(head -> {
                    head.image(Icon.music).size(24f).padRight(8f).color(Pal.accent);
                    head.label(() -> {
                        if(!player.active()) return Core.bundle.get("monitor.music.none");
                        if(player.loading()) return Core.bundle.get("monitor.music.loading");
                        return player.title();
                    }).color(Pal.accent).left().ellipsis(true).width(230f);
                }).growX().row();

                panel.table(controls -> {
                    controls.button(Icon.left, Styles.cleari, player::prev).size(40f).tooltip("@monitor.music.prev");
                    controls.button(Icon.play, Styles.cleari, player::toggle).size(40f)
                        .update(b -> b.getStyle().imageUp = player.playing() ? Icon.pause : Icon.play)
                        .tooltip("@monitor.music.play");
                    controls.button(Icon.cancel, Styles.cleari, player::stop).size(40f).tooltip("@monitor.music.stop");
                    controls.button(Icon.right, Styles.cleari, player::next).size(40f).tooltip("@monitor.music.next");
                    controls.button(Icon.list, Styles.cleari, () -> new orbital.ui.dialogs.MonitorMusicDialog().show()).size(40f).tooltip("@monitor.music.list");
                }).padTop(6f).row();

                panel.add(new Bar(
                    () -> player.active()
                        ? orbital.core.UI.formatTime(player.position() * 60f) + " / " + orbital.core.UI.formatTime(player.length() * 60f)
                        : "",
                    () -> Pal.accent,
                    player::progress
                )).growX().height(20f).padTop(6f);
            }).padTop(6f);
        }

        @Override
        public void draw(LongSeq graphicsBuffer){
            int added = Math.min(graphicsBuffer.size, LExecutor.maxDisplayBuffer - commands.size);

            for(int i = 0; i < added; i++){
                commands.addLast(graphicsBuffer.items[i]);
            }

            operations++;
        }

        public void ensureBuffer() {
            if(buffer == null){
                buffer = new FrameBuffer(displaySize, displaySize);
                //clear the buffer - some OSs leave garbage in it
                buffer.begin(backgroundColor);
                buffer.end();
            }
        }

        public void getBufferRegion(TextureRegion region){
            if(rootDisplay.buffer != null){
                region.set(rootDisplay.buffer.getTexture(), 0, rootDisplay.buffer.getTexture().height,
                rootDisplay.buffer.getTexture().width, -rootDisplay.buffer.getTexture().height);
            }
        }

        public void processCommands(){
            //don't bother processing commands if displays are off
            if(!commands.isEmpty() && buffer != null){
                processing = true;

                //force update of off-screen displays used as a source in commandImage
                for (int i = 0; i < commands.size; i++){
                    long c = commands.get(i);
                    if(DisplayCmd.type(c) != commandImage) continue;
                    int packed = (DisplayCmd.p4(c) << 10) | DisplayCmd.p1(c);
                    int ctype = packed & 0x1F;
                    if(ctype != displayDrawType) continue;

                    int id = packed >> 5;
                    if(id != index && id < displays.size && id >= 0 && displays.get(id).buffer != null){
                        LogicDisplayBuild source = displays.get(id).rootDisplay;
                        if(source.isAdded() && !source.processing){
                            source.rootDisplay.processCommands();
                        }
                    }
                }

                Draw.draw(Draw.z(), () -> {
                    if(buffer == null || commands.isEmpty()) return;

                    Tmp.m1.set(Draw.proj());
                    Tmp.m2.set(Draw.trans());
                    Draw.proj(0, 0, buffer.getWidth(), buffer.getHeight());
                    if(transform != null){
                        Draw.trans(transform);
                    }
                    buffer.begin();
                    Draw.color(color);
                    Lines.stroke(stroke);

                    while(!commands.isEmpty()){
                        long c = commands.removeFirst();
                        int type = DisplayCmd.type(c);
                        int x = unpackSign(DisplayCmd.x(c)), y = unpackSign(DisplayCmd.y(c)),
                        p1 = unpackSign(DisplayCmd.p1(c)), p2 = unpackSign(DisplayCmd.p2(c)), p3 = unpackSign(DisplayCmd.p3(c)), p4 = unpackSign(DisplayCmd.p4(c));

                        switch(type){
                            case commandClear -> {
                                //discard any pending batched sprites, so they don't get drawn over the cleared screen later
                                Draw.discard();
                                Core.graphics.clear(x / 255f, y / 255f, p1 / 255f, 1f);
                            }
                            case commandLine -> Lines.line(x, y, p1, p2);
                            case commandRect -> Fill.crect(x, y, p1, p2);
                            case commandLineRect -> Lines.rect(x, y, p1, p2);
                            case commandPoly -> Fill.poly(x, y, Math.min(p1, maxSides), p2, p3);
                            case commandLinePoly -> Lines.poly(x, y, Math.min(p1, maxSides), p2, p3);
                            case commandTriangle -> Fill.tri(x, y, p1, p2, p3, p4);
                            case commandColor -> Draw.color(this.color = Color.toFloatBits(x, y, p1, p2));
                            case commandStroke -> Lines.stroke(this.stroke = x);
                            case commandImage -> {
                                int packed = (DisplayCmd.p4(c) << 10) | DisplayCmd.p1(c);
                                int ctype = packed & 0x1F;
                                int id = packed >> 5;
                                if(ctype == displayDrawType){
                                    if(id != index && id < displays.size && id >= 0 && displays.get(id).buffer != null){
                                        displays.get(id).rootDisplay.getBufferRegion(Tmp.tr1);
                                        Draw.rect(Tmp.tr1, x, y, p2, p2 / Tmp.tr1.ratio(), p3);
                                    }
                                }else if(ctype < ContentType.all.length && Vars.content.getByID(ContentType.all[ctype], id) instanceof UnlockableContent u){
                                    var icon = u.fullIcon;
                                    Draw.rect(icon, x, y, p2, p2 / icon.ratio(), p3);
                                }
                            }
                            case commandPrint -> {
                                var glyph = Fonts.logic.getData().getGlyph((char)p1);
                                if(glyph != null){
                                    Tmp.tr1.set(Fonts.logic.getRegion().texture);
                                    Tmp.tr1.set(glyph.u, glyph.v2, glyph.u2, glyph.v);

                                    Draw.rect(Tmp.tr1, x + Tmp.tr1.width/2f + glyph.xoffset, y + Tmp.tr1.height/2f + glyph.yoffset + Fonts.logic.getData().capHeight + Fonts.logic.getData().ascent, Tmp.tr1.width, Tmp.tr1.height);
                                }
                            }
                            case commandTranslate -> Draw.trans((transform == null ? (transform = new Mat()) : transform).translate(x, y));
                            case commandScale -> Draw.trans((transform == null ? (transform = new Mat()) : transform).scale(x * scaleStep, y * scaleStep));
                            case commandRotate-> Draw.trans((transform == null ? (transform = new Mat()) : transform).rotate(p1));
                            case commandResetTransform -> Draw.trans((transform == null ? (transform = new Mat()) : transform).idt());
                        }
                    }

                    buffer.end();
                    Draw.proj(Tmp.m1);
                    Draw.trans(Tmp.m2);
                    Draw.reset();
                });

                processing = false;
            }
        }

        @Override
        public byte version(){
            return 1;
        }

        @Override
        public void write(Writes write){
            super.write(write);

            if(transform != null){
                write.bool(true);
                for(int i = 0; i < transform.val.length; i++){
                    write.f(transform.val[i]);
                }
            }else{
                write.bool(false);
            }
        }

        @Override
        public void read(Reads read, byte revision){
            super.read(read, revision);

            if(revision >= 1){
                boolean hasTransform = read.bool();
                if(hasTransform){
                    transform = new Mat();

                    for(int i = 0; i < transform.val.length; i++){
                        transform.val[i] = read.f();
                    }
                }
            }
        }

        @Override
        public void add(){
            super.add();

            index = displays.size;
            displays.add(this);
        }

        @Override
        public void remove(){
            super.remove();

            //the player belongs to the monitor: losing the monitor turns it off
            if(musicPlayer && Vars.control != null){
                Vars.control.sound.monitor.stop();
            }

            if(index != -1){
                LogicDisplayBuild last = displays.get(displays.size - 1);
                last.index = index;
                displays.set(index, last);
                displays.remove(displays.size - 1);
                index = -1;
            }

            if(buffer != null){
                buffer.dispose();
                buffer = null;
            }
        }
    }

    static int unpackSign(int value){
        return (value & 0b0111111111) * ((value & (0b1000000000)) != 0 ? -1 : 1);
    }

    public enum GraphicsType{
        clear,
        color,
        //virtual
        col,
        stroke,
        line,
        rect,
        lineRect,
        poly,
        linePoly,
        triangle,
        image,
        //note that this command actually only draws 1 character, unpacked in instruction
        print,
        translate,
        scale,
        rotate,
        reset
        ;

        public static final GraphicsType[] all = values();
    }

    @Struct
    static class DisplayCmdStruct{
        @StructField(4)
        public int type;

        //at least 9 bits are required for full 360 degrees
        @StructField(10)
        public int x, y, p1, p2, p3, p4;
    }
}
