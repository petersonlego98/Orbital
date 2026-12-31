package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.scene.*;
import arc.scene.actions.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.core.UI;
import orbital.game.BuildingLevels;
import orbital.game.ModuleLevels;
import orbital.ctype.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.Item;
import orbital.type.ItemRarity;
import orbital.world.Block;
import orbital.world.blocks.production.Drill;
import orbital.input.*;
import orbital.ui.*;
import orbital.world.meta.*;

import static arc.Core.*;
import static orbital.Vars.*;

public class ContentInfoDialog extends BaseDialog{

    public ContentInfoDialog(){
        super("@info.title");

        addCloseButton();

        //explicit X close button: module info cards open this same dialog and need a
        //visible close affordance at the top of the button row
        float closeSize = DesktopLayout.s(64f);
        buttons.button(Icon.cancel, Styles.clearNonei, this::hide).size(closeSize).padLeft(DesktopLayout.s(8f))
            .get().resizeImage(closeSize * 0.6f);

        keyDown(key -> {
            if(key == Binding.blockInfo.value.key){
                Core.app.post(this::hide);
            }
        });
    }

    /** Fills a table with the exact information shown when inspecting content in the game. */
    public void buildInfo(Table table, UnlockableContent content){
        buildInfo(table, content, DesktopLayout.active() ? Math.min(DesktopLayout.width() - 120f, 1100f) : 500f);
    }

    /** @param width usable width for wrapped description and details. */
    public void buildInfo(Table table, UnlockableContent content, float width){
        buildInfo(table, content, width, true);
    }

    /** Builds the info panel with green next-level gains on every card. */
    public void buildInfo(Table table, UnlockableContent content, float width, boolean withTitle,
                          @Nullable arc.func.Floatf<Item> mineralGain, @Nullable arc.func.Floatf<Stat> otherGain,
                          @Nullable arc.func.Floatf<Stat> scale, float damageNextScale){
        buildInfo(table, content, width, withTitle, mineralGain, otherGain, scale, damageNextScale, 1);
    }

    /**
     * @param level building level being previewed; stats with non-linear curves (e.g. the
     * InterplanetaryDrill restoration) read it through {@link StatValues#statLevel}.
     */
    public void buildInfo(Table table, UnlockableContent content, float width, boolean withTitle,
                          @Nullable arc.func.Floatf<Item> mineralGain, @Nullable arc.func.Floatf<Stat> otherGain,
                          @Nullable arc.func.Floatf<Stat> scale, float damageNextScale, int level){
        StatValues.drillGain = mineralGain;
        StatValues.statGain = otherGain;
        StatValues.statScale = scale;
        StatValues.drillScale = scale == null ? 1f : scale.get(Stat.drillSpeed);
        StatValues.bulletScale = scale == null ? 1f : scale.get(Stat.damage);
        StatValues.bulletNextScale = damageNextScale;
        float productionTimeScale = scale == null ? 1f : scale.get(Stat.productionTime);
        StatValues.craftScale = productionTimeScale <= 0f ? 1f : 1f / productionTimeScale;
        StatValues.statLevel = Math.max(1, level);
        try{
            buildInfo(table, content, width, withTitle);
        }finally{
            StatValues.drillGain = null;
            StatValues.statGain = null;
            StatValues.statScale = null;
            StatValues.statGainPercent = null;
            StatValues.drillScale = 1f;
            StatValues.bulletScale = 1f;
            StatValues.bulletNextScale = 1f;
            StatValues.craftScale = 1f;
            StatValues.statLevel = 1;
        }
    }

    /** @param withTitle whether the icon and name row is drawn. */
    public void buildInfo(Table table, UnlockableContent content, float width, boolean withTitle){
        //compute stats every time
        var stats = content.computeStats();
        var statMap = stats.toMap();

        if(withTitle){
            table.table(title1 -> {
                title1.image(content.uiIcon).size(DesktopLayout.s(iconXLarge)).scaling(Scaling.fit);
                title1.add("[accent]" + content.localizedName + (settings.getBool("console") ? "\n[gray]" + content.name : "")).padLeft(5);
            });
            table.row();
        }

        //rarity of mineable minerals, derived from the ore hardness
        Item mineral = null;
        if(content instanceof Item item && item.hardness > 0){
            mineral = item;
        }else if(content instanceof Block block && block.itemDrop != null && block.itemDrop.hardness > 0){
            mineral = block.itemDrop;
        }
        if(mineral != null){
            ItemRarity rarity = ItemRarity.of(mineral);
            table.add(rarity.localized().toUpperCase()).color(rarity.color()).left().padTop(4f);
            table.add("  " + Core.bundle.get("minerals.hardness") + " " + mineral.hardness)
                .color(Pal.lightishGray).left().row();
        }

        if(state.isGame() && state.data.isPatched(content)){
            table.table(t -> {
                t.image(Icon.info).color(Pal.lightishGray);
                t.add("@database.patched").color(Pal.lightishGray).padLeft(4f);
            }).pad(4f).left();

            table.row();
        }

        if(content.description != null){
            var any = statMap.size > 0;

            if(any){
                table.add("@category.purpose").color(Pal.accent).fillX().padTop(10);
                table.row();
            }

            table.add("[lightgray]" + UI.formatIcons(content.displayDescription())).wrap().fillX().padLeft(any ? 10 : 0).width(width).padTop(any ? 0 : 10).left();
            table.row();

            if(!stats.useCategories && any){
                table.add("@category.general").fillX().color(Pal.accent);
                table.row();
            }
        }

        for(StatCat cat : statMap.keys()){
            var map = statMap.get(cat);

            if(map.size == 0) continue;

            if(stats.useCategories){
                table.add(cat.localized()).color(Pal.accent).fillX();
                table.row();
            }

            for(Stat stat : map.keys()){
                table.table(inset -> {
                    inset.left();
                    String statName = stat.localized();
                    //stat names must stay on one line: a wrapped name made its value land
                    //on top of the last word (e.g. "Tempo de Reparo Total do Bloco")
                    boolean longName = statName.length() > 22;
                    stats.statInfo(inset.add("[lightgray]" + statName + ":[] ").left().top()
                        .with(l -> {
                            l.setWrap(false);
                            //very long names would clip their value at the panel edge
                            if(longName) l.setFontScale(0.55f);
                        }), stat);
                    Seq<StatValue> arr = map.get(stat);
                    boolean inlineGain = stat == Stat.liquidCapacity || stat == Stat.itemCapacity || stat == Stat.drillSpeed;
                    if(inlineGain){
                        //icon, amount and unit label together on a new left-aligned line
                        Table reading = new Table();
                        reading.left();
                        for(StatValue value : arr) value.display(reading);
                        float scale = StatValues.statScale == null ? 1f : StatValues.statScale.get(stat);
                        for(int i = 0; i < reading.getChildren().size; i++){
                            Element child = reading.getChildren().get(i);
                            if(scale != 1f) scaleLabel(child, scale);
                            //these readings contain short numbers; wrapping split "20" into
                            //"2" and "0" on narrow cards, so keep each label on one line
                            flatLabel(child);
                        }
                        String gainText = gainText(stat);
                        if(!gainText.isEmpty()){
                            reading.add(gainText).right().padLeft(6f)
                                .color(gainText.startsWith("+") ? Color.valueOf("8dff9bff") : Color.valueOf("ff8d8dff"));
                        }
                        inset.row();
                        inset.add(reading).left().colspan(Math.max(1, inset.getColumns())).row();
                    }else{
                        for(StatValue value : arr){
                            int before = inset.getChildren().size;
                            value.display(inset);
                            float scale = StatValues.statScale == null ? 1f : StatValues.statScale.get(stat);
                            //long readings must wrap inside the panel instead of spilling out
                            for(int i = before; i < inset.getChildren().size; i++){
                                Element child = inset.getChildren().get(i);
                                if(scale != 1f) scaleLabel(child, scale);
                                wrapLabels(child, width - 16f);
                                if(longName) scaleFont(child, 0.55f);
                            }
                            inset.add().size(10f);
                            //item speed boxes in the crafting section go one below the other
                            if(cat == StatCat.crafting) inset.row();
                        }
                    }
                    if(!inlineGain){
                        String gain = gainText(stat);
                        if(!gain.isEmpty()){
                            inset.add(gain).right().padLeft(6f)
                                .color(gain.startsWith("+") ? Color.valueOf("8dff9bff") : Color.valueOf("ff8d8dff"));
                        }
                    }
                }).fillX().padLeft(10);
                table.row();
            }
        }

        if(content.details != null){
            table.add("[gray]" + (content.unlocked() || !content.hideDetails ? UI.formatIcons(content.details) : Iconc.lock + " " + Core.bundle.get("unlock.incampaign"))).pad(6).padTop(20).width(width).wrap().fillX();
            table.row();
        }

        //TODO: move this into a final end-game credit sequence. this is temporary and thus not localized
        if(content.credit != null){
            table.row();
            table.add(Core.bundle.format("content.createdby", content.credit)).color(Color.gray).padTop(40f).row();
        }

        if(settings.getBool("console")){
            table.button("@viewfields", Icon.link, Styles.grayt, () -> {
                Class<?> contentClass = content.getClass();
                if(contentClass.isAnonymousClass()) contentClass = contentClass.getSuperclass();

                Core.app.openURI("https://orbitalgame.github.io/wiki/Modding%20Classes/" + contentClass.getSimpleName());
            }).margin(8f).pad(4f).padTop(16f).size(300f, 50f).row();
        }

        content.displayExtra(table);
        DesktopLayout.scaleLabels(table, DesktopLayout.scale());
    }

    /**
     * @return the green reading for this stat's next level: a percentage when the evolution
     * preview provides one, otherwise the absolute gain; empty when the stat does not change.
     */
    private static String gainText(Stat stat){
        if(StatValues.statGainPercent != null){
            float percent = StatValues.statGainPercent.get(stat);
            if(Math.abs(percent) < 0.0001f) return "";
            return (percent > 0f ? "+" : "") + Strings.autoFixed(percent, 1) + "%";
        }
        if(StatValues.statGain == null) return "";
        float gain = StatValues.statGain.get(stat);
        if(Math.abs(gain) <= 0f) return "";
        return (gain > 0f ? "+" : "") + Strings.autoFixed(gain, 2);
    }

    /** Scales the first number in a displayed stat label by the block's level factor. */
    private static void scaleLabel(Element element, float scale){
        if(element instanceof Label label){
            String text = label.getText().toString();
            //labels marked no-scale are left alone; scale-last labels (sentences such as the
            //ShockMine damage line) scale their last number instead of the first
            if("no-scale".equals(label.name)) return;
            boolean last = "scale-last".equals(label.name);
            int start = -1, end = -1;
            if(last){
                for(int i = text.length() - 1; i >= 0; i--){
                    if(text.charAt(i) >= '0' && text.charAt(i) <= '9'){
                        end = i + 1;
                        start = i;
                        break;
                    }
                }
                if(start < 0) return;
                boolean dot = false;
                while(start > 0){
                    char c = text.charAt(start - 1);
                    if(c >= '0' && c <= '9'){ start--; continue; }
                    if((c == '.' || c == ',') && !dot && start >= 2
                        && text.charAt(start - 2) >= '0' && text.charAt(start - 2) <= '9'){
                        dot = true; start--; continue;
                    }
                    break;
                }
                dot = false;
                while(end < text.length()){
                    char c = text.charAt(end);
                    if(c >= '0' && c <= '9'){ end++; continue; }
                    if((c == '.' || c == ',') && !dot && end + 1 < text.length()
                        && text.charAt(end + 1) >= '0' && text.charAt(end + 1) <= '9'){
                        dot = true; end++; continue;
                    }
                    break;
                }
            }else{
                for(int i = 0; i < text.length(); i++){
                    if(text.charAt(i) >= '0' && text.charAt(i) <= '9'){
                        start = i;
                        end = i;
                        boolean dot = false;
                        while(end < text.length()){
                            char c = text.charAt(end);
                            if(c >= '0' && c <= '9'){ end++; continue; }
                            if((c == '.' || c == ',') && !dot && end + 1 < text.length()
                                && text.charAt(end + 1) >= '0' && text.charAt(end + 1) <= '9'){
                                dot = true; end++; continue;
                            }
                            break;
                        }
                        break;
                    }
                }
                if(start < 0) return;
            }
            String number = text.substring(start, end);
            try{
                float value = Float.parseFloat(number.replace(',', '.'));
                //explicit rounding keeps small integer stats (e.g. capacity 10 × 1.06)
                //from truncating back to 10 and looking unchanged after an upgrade
                boolean dot = number.indexOf('.') >= 0 || number.indexOf(',') >= 0;
                String scaled = dot ? Strings.autoFixed(value * scale, 2)
                    : String.valueOf(Math.round(value * scale));
                label.setText(text.substring(0, start) + scaled + text.substring(end));
            }catch(Exception ignored){}
        }else if(element instanceof Group group){
            for(Element child : group.getChildren()) scaleLabel(child, scale);
        }
    }

    /** Shrinks a displayed value to match its long stat name. */
    private static void scaleFont(Element element, float scale){
        if(element instanceof Label label){
            label.setFontScale(scale);
        }else if(element instanceof Group group){
            for(Element child : group.getChildren()) scaleFont(child, scale);
        }
    }

    /** Keeps short capacity/speed readings on one line so numbers never break in half. */
    private static void flatLabel(Element element){
        if(element instanceof Label label){
            label.setWrap(false);
            label.setAlignment(Align.left);
            label.setFontScale(0.7f);
        }else if(element instanceof Group group){
            for(Element child : group.getChildren()) flatLabel(child);
        }
    }

    /** Keeps every label inside the available width, including labels nested in value tables. */
    private static void wrapLabels(Element element, float width){
        //ammo and mineral cards pack several short readings into one column; a wrapped
        //label takes two rows while the next stat is added on only one, so they overlap
        if(element instanceof Table t && t.getBackground() == Styles.grayPanel){
            flatLabel(element);
            return;
        }
        if(element instanceof Label label){
            //short readings (ammo damage + gain, "20 Unidades de líquido") must stay on
            //one line; wrapping them split "20" in half and collided with the next stat.
            //Colour tags ([stat], [lime]) are not drawn, so measure the visible text only.
            String plain = label.getText().toString().replaceAll("\\[[^\\]]*\\]", "");
            boolean shortLabel = plain.length() <= 30;
            label.setWrap(!shortLabel);
            label.setAlignment(Align.left);
            label.setFontScale(0.7f);
            if(!shortLabel) label.setWidth(width + 120f);
        }else if(element instanceof Group group){
            for(Element child : group.getChildren()) wrapLabels(child, width);
        }
    }

    public void show(UnlockableContent content){
        show(content, null);
    }

    /** Shows the info for a placed block, scaled by the team's shared level for that block. */
    public void showBlock(Block block){
        show(block, BuildingLevels.sharedLevel(block, player == null ? null : player.team(), null));
    }

    private void show(UnlockableContent content, @Nullable Integer level){
        cont.clear();

        Table table = new Table();
        table.margin(DesktopLayout.s(10f));
        if(level != null && level > 1 && content instanceof Block block){
            arc.func.Floatf<Stat> scale = BuildingLevels.statScales(block, level);
            float width = DesktopLayout.active() ? Math.min(DesktopLayout.width() - 120f, 1100f) : 500f;
            buildInfo(table, content, width, true, null, null, scale, scale.get(Stat.damage), level);
        }else{
            buildInfo(table, content);
        }

        ScrollPane pane = new ScrollPane(table);
        table.marginRight(30f);
        //TODO: some things (e.g. reconstructor requirements) are too long and screw up the layout
        //pane.setScrollingDisabled(true, false);
        cont.add(pane);

        if(isShown()){
            show(scene, Actions.fadeIn(0f));
        }else{
            show();
        }
    }

}
