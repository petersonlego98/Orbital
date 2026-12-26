package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.input.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.event.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.core.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.input.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.*;
import orbital.world.blocks.*;
import orbital.world.blocks.defense.*;
import orbital.world.blocks.defense.turrets.*;
import orbital.world.blocks.production.Drill;
import orbital.world.blocks.units.*;
import orbital.world.meta.Stat;

import static orbital.Vars.*;
import static orbital.gen.Tex.*;

/**
 * Module upgrade screen. The old tech-tree view was replaced by four category sections:
 * mining, weapon, hull and support. Every module has a persistent level, an item cost taken
 * from the global inventory and a short timed upgrade.
 */
public class ResearchDialog extends BaseDialog{
    //shared with the construction evolution dialog, which mirrors this screen
    static final Color cyan = Color.valueOf("8ddcff");
    private static final Color badgeCyan = Color.valueOf("a8e6ff");
    static final Color panel = Color.valueOf("16265cff");
    static final Color cardBg = Color.valueOf("27373dff");

    private enum Category{
        mining(new Color(0xf2a541ff)),
        weapon(new Color(0xe05252ff)),
        hull(new Color(0x6fa8dcff)),
        support(new Color(0x76c893ff));

        final Color color;

        Category(Color color){
            this.color = color;
        }

        String localized(){
            return Core.bundle.get("research.modules.category." + name());
        }
    }

    private static class Entry{
        final String key;
        final String name;
        final TextureRegion icon;
        final @Nullable Block block;
        final Category category;

        Entry(String key, String name, TextureRegion icon, @Nullable Block block, Category category){
            this.key = key;
            this.name = name;
            this.icon = icon;
            this.block = block;
            this.category = category;
        }
    }

    private final Seq<Entry> entries = new Seq<>();
    private Table upgrades, sections;
    private float rebuildClock, contentWidth;
    private @Nullable Entry selected;
    private boolean detailWasUpgrading;
    private ScrollPane.ScrollPaneStyle paneStyle;
    /** True when the top toggle shows the construction evolution menu instead of the module research. */
    private boolean evolutionMode;
    private @Nullable BuildingEvolutionDialog evolution;

    public ResearchDialog(){
        super("@research");

        //upgrades keep running while the player is looking at the screen
        shouldPause = false;

        paneStyle = new ScrollPane.ScrollPaneStyle(Styles.smallPane);
        paneStyle.vScroll = Styles.none;
        paneStyle.vScrollKnob = Styles.none;
        paneStyle.hScroll = Styles.none;
        paneStyle.hScrollKnob = Styles.none;

        buildList();

        //the top bar already has Back and Close; the generic bottom "Voltar" is redundant
        keyDown(key -> {
            if(key == Binding.research.value.key || key == KeyCode.back || key == KeyCode.escape){
                if(evolutionMode && evolution != null && evolution.hasDetail()){
                    evolution.back();
                    return;
                }
                if(selected != null) buildList();
                else hide();
            }
        });
        shown(this::buildList);
        onResize(() -> {
            if(evolutionMode){
                buildEvolution();
                return;
            }
            if(selected == null) buildList();
            else buildDetail(selected);
        });
        update(() -> {
            if(!isShown()) return;
            if(evolutionMode){
                if(evolution != null) evolution.tick(Time.delta);
                return;
            }
            if(selected != null){
                boolean upgrading = ModuleLevels.upgrading(selected.key);
                if(detailWasUpgrading && !upgrading) buildDetail(selected);
                detailWasUpgrading = upgrading;
                return;
            }
            rebuildClock += Time.delta;
            if(rebuildClock >= 0.5f){
                rebuildClock = 0f;
                //only the small "upgrades in progress" strip changes; rebuilding the whole
                //category grid here made every card blink and reset the scroll position
                refreshActive();
            }
        });

        collectEntries();
    }

    /** Rebuilds the category list; called when the dialog opens or the detail screen goes back. */
    private void buildList(){
        if(evolutionMode){
            if(evolution != null) evolution.reset();
            buildEvolution();
            return;
        }
        contentWidth = ResearchLayout.contentWidth();
        selected = null;
        cont.clear();
        cont.background(TurretLoadoutDialog.tinted(Tex.pane, panel));
        cont.top().left();

        cont.pane(paneStyle, pane -> {
            pane.top().left();
            addModeHeader(pane);

            upgrades = new Table();
            pane.add(upgrades).width(contentWidth).padBottom(DesktopLayout.s(10f)).row();

            sections = new Table();
            pane.add(sections).width(contentWidth);
        }).grow().with(pane -> pane.setScrollingDisabled(true, false));

        rebuild();
    }

    /** Top row shared by both menus: the Modules/Evolution buttons and the close button. */
    private void addModeHeader(Table pane){
        float u = DesktopLayout.scale();
        Table title = new Table();
        title.left();
        modeButton(title, "@research.modules.title", false);
        modeButton(title, "@building.level.evolution", true);
        title.add().growX();
        float closeSize = DesktopLayout.s(44f);
        title.button(Icon.cancel, Styles.defaulti, this::hide).size(closeSize).tooltip("@research.detail.close")
            .get().resizeImage(closeSize * 0.6f);
        DesktopLayout.scaleLabels(title, u);
        pane.add(title).growX().padBottom(DesktopLayout.s(8f)).row();
    }

    /** Adds one top button; the active menu is drawn in the cyan accent colour. */
    private void modeButton(Table table, String text, boolean showEvolution){
        TextButton button = table.button(text, Styles.clearTogglet, () -> setEvolutionMode(showEvolution))
            .padRight(DesktopLayout.s(12f)).height(DesktopLayout.s(44f)).minWidth(DesktopLayout.s(210f))
            .name(showEvolution ? "research-evolution" : "research-modules").get();
        button.getLabel().setStyle(Styles.outlineLabel);
        button.getLabel().setWrap(false);
        button.setChecked(evolutionMode == showEvolution);
        button.getLabel().setColor(evolutionMode == showEvolution ? cyan : Color.lightGray);
    }

    /** Switches the whole menu between module research and the construction evolution list. */
    private void setEvolutionMode(boolean value){
        if(evolutionMode == value) return;
        evolutionMode = value;
        selected = null;
        if(evolution != null) evolution.reset();
        buildList();
    }

    /** Rebuilds the evolution side of this menu: the list or one construction's detail. */
    private void buildEvolution(){
        contentWidth = ResearchLayout.contentWidth();
        selected = null;
        cont.clear();
        cont.background(TurretLoadoutDialog.tinted(Tex.pane, panel));
        cont.top().left();

        BuildingEvolutionDialog evo = evolution();
        if(evo.hasDetail()){
            evo.renderDetail(cont);
            return;
        }
        cont.pane(paneStyle, pane -> {
            pane.top().left();
            addModeHeader(pane);
            evo.renderList(pane, contentWidth);
        }).grow().with(pane -> pane.setScrollingDisabled(true, false));
    }

    private BuildingEvolutionDialog evolution(){
        if(evolution == null){
            evolution = new BuildingEvolutionDialog();
            evolution.embed(this::buildEvolution, this::hide);
        }
        return evolution;
    }

    private void collectEntries(){
        entries.clear();

        for(Block block : content.blocks()){
            //moduleOnly blocks are deliberately hidden from the build menu, so isVisible() cannot filter here
            //storage bays (container, vault, liquid tanks) are modules whose blocks stay buildable
            if(!block.moduleOnly && !SupportModuleCategory.isStorage(block)) continue;

            SupportModuleCategory support = SupportModuleCategory.of(block);
            Category category;
            if(support == SupportModuleCategory.mining){
                category = Category.mining;
            }else if(support == SupportModuleCategory.armor){
                category = Category.hull;
            }else if(block instanceof Turret || support == null){
                category = Category.weapon;
            }else{
                category = Category.support;
            }

            TextureRegion icon = block.uiIcon != null && block.uiIcon.found() ? block.uiIcon : Core.atlas.find("error");
            entries.add(new Entry(block.name, block.localizedName, icon, block, category));
        }

        //native hull weapons are modules too, even though they have no block or tech node
        for(WeaponModules.Group group : WeaponModules.groups()){
            TextureRegion icon = null;
            for(WeaponModules.Definition definition : group.tiers){
                if(definition == null) continue;
                if(definition.weapon.region != null && definition.weapon.region.found()){
                    icon = definition.weapon.region;
                }else if(definition.unit.uiIcon != null && definition.unit.uiIcon.found()){
                    icon = definition.unit.uiIcon;
                }
                if(icon != null) break;
            }
            if(icon == null) icon = Core.atlas.find("error");
            entries.add(new Entry("weapon-" + group.key, group.name, icon, null, Category.weapon));
        }
    }

    /** Rebuilds only the active-upgrade strip, leaving the module cards untouched. */
    private void refreshActive(){
        if(upgrades == null) return;
        upgrades.clear();

        float u = DesktopLayout.scale();
        Seq<String> active = ModuleLevels.upgrading();
        if(active.isEmpty()){
            upgrades.label(() -> Core.bundle.get("research.modules.none")).color(Color.lightGray).left();
            DesktopLayout.scaleLabels(upgrades, u);
            return;
        }

        int shown = 0;
        for(String key : active){
            if(shown++ >= 3) break;
            Entry entry = entries.find(e -> e.key.equals(key));
            if(entry == null) continue;

            Table card = new Table(Tex.button);
            card.left();
            card.margin(DesktopLayout.s(6f));
            card.add(new Image(new TextureRegionDrawable(entry.icon))).size(DesktopLayout.s(30f)).padRight(DesktopLayout.s(8f));
            card.label(() -> entry.name + " [lightgray]" + Core.bundle.get("research.modules.upgrading")).left().wrap().growX();
            card.row();
            card.add(new Bar(
                () -> UI.formatTime(ModuleLevels.remaining(key) * 60f),
                () -> cyan,
                () -> ModuleLevels.progress(key)
            )).colspan(2).height(DesktopLayout.s(18f)).growX().padTop(DesktopLayout.s(4f));
            upgrades.add(card).growX().padBottom(DesktopLayout.s(4f)).row();
        }
        DesktopLayout.scaleLabels(upgrades, u);
    }

    private void rebuild(){
        if(selected != null || upgrades == null || sections == null) return;
        upgrades.clear();
        sections.clear();

        refreshActive();

        for(Category category : Category.values()){
            Table block = new Table();
            block.left();
            //a drawn outline gives the frame visible sides and a thicker stroke than the nine-patch
            block.background(new BaseDrawable(){
                @Override
                public void draw(float x, float y, float width, float height){
                    Lines.stroke(3f, category.color);
                    Lines.rect(x + 1f, y + 1f, width - 2f, height - 2f);
                    Draw.reset();
                }
            });

            float u = DesktopLayout.scale();
            Table header = new Table(framed(TurretLoadoutDialog.tinted(Tex.pane, category.color), category.color));
            header.margin(DesktopLayout.s(6f));
            header.add(category.localized()).style(Styles.outlineLabel).center();
            block.add(header).growX().fillX().height(DesktopLayout.s(42f)).padTop(DesktopLayout.s(8f)).row();

            Table grid = new Table();
            grid.left();
            int columns = ResearchLayout.columns(contentWidth);
            float cardWidth = ResearchLayout.cardWidth(contentWidth, columns);
            int index = 0;
            for(Entry entry : entries){
                if(entry.category != category) continue;
                grid.add(moduleCard(entry, category.color)).size(cardWidth, ResearchLayout.cardHeight()).pad(ResearchLayout.cardPad()).left();
                if(++index % columns == 0) grid.row();
            }
            if(index % columns != 0) grid.row();
            block.add(grid).left().growX();
            sections.add(block).left().growX().fillX().row();
        }
        DesktopLayout.scaleLabels(sections, DesktopLayout.scale());
    }

    private Stack moduleCard(Entry entry, Color color){
        Table card = new Table(framed(TurretLoadoutDialog.tinted(Tex.pane, cardBg), color));
        //the whole body must be touchable, not only its icon and bars
        card.touchable = Touchable.enabled;
        card.top().left();
        card.defaults().left();
        card.margin(DesktopLayout.s(5f));

        Image icon = new Image(new TextureRegionDrawable(entry.icon));
        icon.setScaling(Scaling.fit);
        icon.touchable = Touchable.disabled;
        card.add(icon).size(DesktopLayout.s(42f)).padRight(DesktopLayout.s(4f));

        Table badge = new Table(TurretLoadoutDialog.tinted(Tex.whiteui, badgeCyan));
        badge.touchable = Touchable.disabled;
        badge.margin(DesktopLayout.s(2f));
        Label levelLabel = new Label(() -> Integer.toString(ModuleLevels.level(entry.key)));
        levelLabel.setFontScale(0.9f);
        badge.add(levelLabel).color(Color.valueOf("16242bff")).center();
        boolean showBadge = ModuleLevels.level(entry.key) == 1;
        if(showBadge) card.add(Styles.newBadge()).right().top().padRight(DesktopLayout.s(4f));
        card.add(badge).size(DesktopLayout.s(22f)).right().top().row();

        card.add(resourceMeter(entry)).colspan(showBadge ? 3 : 2).height(DesktopLayout.s(22f)).growX().padTop(DesktopLayout.s(6f)).row();

        //an invisible layer above the whole card catches every tap, including the gaps
        card.touchable = Touchable.childrenOnly;
        final boolean[] pressed = {false};
        Element hit = new Element(){
            @Override
            public void draw(){
                if(pressed[0] && !Core.input.isTouched()) pressed[0] = false;
                if(pressed[0]){
                    Draw.color(cyan, 0.25f);
                    Fill.rect(x, y, width, height);
                    Draw.reset();
                }
            }
        };
        hit.touchable = Touchable.enabled;
        hit.addListener(new ElementGestureListener(){
            @Override
            public void touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                pressed[0] = true;
                super.touchDown(event, x, y, pointer, button);
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                pressed[0] = false;
                super.touchUp(event, x, y, pointer, button);
            }

            @Override
            public void pan(InputEvent event, float x, float y, float deltaX, float deltaY){
                pressed[0] = false;
                super.pan(event, x, y, deltaX, deltaY);
            }

            @Override
            public void tap(InputEvent event, float x, float y, int count, KeyCode button){
                pressed[0] = false;
                buildDetail(entry);
            }
        });
        hit.addListener(new InputListener(){
            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer){
                pressed[0] = false;
            }
        });
        Stack stack = new Stack();
        stack.add(card);
        stack.add(hit);
        return stack;
    }

    /** Replaces the list with the module detail view. Top bar and upgrade footer are fixed. */
    private void buildDetail(Entry entry){
        contentWidth = ResearchLayout.contentWidth();
        selected = entry;
        detailWasUpgrading = ModuleLevels.upgrading(entry.key);
        cont.clear();
        cont.background(TurretLoadoutDialog.tinted(Tex.pane, panel));
        cont.top().left();

        float u = DesktopLayout.scale();
        float barPad = DesktopLayout.s(6f);
        float barButtonWidth = DesktopLayout.active() ? DesktopLayout.s(170f) : 0f;
        Table bar = new Table();
        bar.left();
        bar.button("@research.detail.back", Icon.left, this::buildList).left().pad(barPad).height(DesktopLayout.s(48f))
            .minWidth(barButtonWidth);
        bar.add().growX();
        bar.button("@research.detail.close", Icon.cancel, this::hide).right().pad(barPad).height(DesktopLayout.s(48f))
            .minWidth(barButtonWidth);
        DesktopLayout.scaleLabels(bar, u);
        cont.add(bar).growX().row();

        cont.pane(paneStyle, pane -> {
            pane.top().left();
            pane.margin(DesktopLayout.s(8f));

            Table head = new Table();
            head.left();
            Image icon = new Image(new TextureRegionDrawable(entry.icon));
            icon.setScaling(Scaling.fit);
            head.add(icon).size(DesktopLayout.s(72f)).padRight(DesktopLayout.s(10f));
            head.table(info -> {
                info.left();
                info.add(entry.name).style(Styles.outlineLabel).color(cyan).left().row();
                info.add(Core.bundle.format("research.detail.level",
                    ModuleLevels.level(entry.key), ModuleLevels.maxLevel)).color(Color.lightGray).left().row();

                //the gain preview only exists while the player can actually pay the upgrade
                if(ModuleLevels.affordability(cost(entry)) >= 1f){
                    Color gainColor = Color.valueOf("8dff9bff");
                    Label gain = new Label(() -> gainText(entry));
                    gain.setFontScale(0.9f);
                    //steady colour: pulsing alpha made the header flicker on every frame
                    gain.setColor(ModuleLevels.upgrading(entry.key) ? gainColor.cpy().a(0.55f) : gainColor);
                    info.add(gain).left().padTop(DesktopLayout.s(3f));
                }
            }).growX();
            DesktopLayout.scaleLabels(head, u);
            pane.add(head).width(contentWidth).row();

            //exactly the same information the game shows when inspecting a block
            Table infoBox = new Table(framed(TurretLoadoutDialog.tinted(Tex.pane, cardBg), entry.category.color));
            infoBox.left();
            infoBox.margin(DesktopLayout.s(8f));
            infoBox.setClip(true);
            if(entry.block != null){
                arc.func.Floatf<Item> mineral = null;
                if(entry.block instanceof Drill drill){
                    int level = ModuleLevels.level(entry.key);
                    float gain = ModuleLevels.production(level + 1) / ModuleLevels.production(level) - 1f;
                    mineral = item -> 60f / drill.getDrillTime(item) * drill.size * drill.size * gain;
                }
                new ContentInfoDialog().buildInfo(infoBox, entry.block, contentWidth - DesktopLayout.s(80f), false,
                    mineral, statGains(entry), statScales(entry),
                    ModuleLevels.combat(ModuleLevels.level(entry.key) + 1));
            }else{
                infoBox.add("@research.detail.description").style(Styles.outlineLabel).color(cyan).left().row();
                infoBox.add(description(entry)).color(Color.lightGray).wrap().growX().row();
                infoBox.add("@research.detail.stats").style(Styles.outlineLabel).color(cyan).left().row();
                infoBox.add(stats(entry)).color(Color.lightGray).wrap().growX();
                DesktopLayout.scaleLabels(infoBox, u);
            }
            pane.add(infoBox).left().width(contentWidth).padTop(DesktopLayout.s(10f)).row();
        }).grow().with(pane -> pane.setScrollingDisabled(true, false)).row();

        Table footer = new Table();
        footer.margin(DesktopLayout.s(4f));
        Table upgrade = new Table(framed(TurretLoadoutDialog.tinted(Tex.pane, cardBg), entry.category.color));
        upgrade.left();
        upgrade.defaults().left();
        upgrade.margin(DesktopLayout.s(8f));
        upgrade.add(resourceMeter(entry)).growX().height(DesktopLayout.s(18f)).row();
        addRequirements(upgrade, entry);

        ItemSeq required = cost(entry);
        boolean needsCore = required.total > 0;
        upgrade.button("@research.modules.upgrade", Icon.upOpen, () -> {
            if(ModuleLevels.level(entry.key) < ModuleLevels.maxLevel && !ModuleLevels.upgrading(entry.key) && ModuleLevels.pay(required)){
                ModuleLevels.start(entry.key);
                buildDetail(entry);
            }
        }).height(DesktopLayout.s(50f)).growX().padTop(DesktopLayout.s(6f)).disabled(b ->
            ModuleLevels.level(entry.key) >= ModuleLevels.maxLevel || ModuleLevels.upgrading(entry.key)
            || (needsCore && ModuleLevels.affordability(required) < 1f)).row();
        upgrade.label(() -> {
            if(needsCore && (!state.isGame() || player == null || player.core() == null)){
                return Core.bundle.get("research.detail.entersector");
            }
            return Core.bundle.format("research.detail.time", UI.formatTime(ModuleLevels.duration(entry.key) * 60f));
        }).color(Color.lightGray).wrap().growX().padTop(DesktopLayout.s(4f)).row();
        DesktopLayout.scaleLabels(upgrade, u);
        footer.add(upgrade).growX().padTop(DesktopLayout.s(6f));
        cont.add(footer).growX();
    }

    /** @return green absolute gains for the stats shown in the info panel. */
    private arc.func.Floatf<Stat> statGains(Entry entry){
        Block block = entry.block;
        if(block == null) return null;
        int level = ModuleLevels.level(entry.key);
        int next = level + 1;
        float combat = ModuleLevels.combat(next) - ModuleLevels.combat(level);
        float capacity = ModuleLevels.capacity(next) - ModuleLevels.capacity(level);
        float tempo = 1f - ModuleLevels.tempo(level) / ModuleLevels.tempo(next);

        if(entry.category == Category.mining){
            return stat -> stat == Stat.itemCapacity ? block.itemCapacity * capacity : 0f;
        }
        if(entry.category == Category.hull){
            return stat -> switch(stat.name){
                case "health" -> block.health * combat;
                case "shieldHealth" -> block instanceof ForceProjector force ? force.shieldHealth * combat : 0f;
                default -> 0f;
            };
        }
        if(entry.category == Category.weapon){
            final float weaponDamage;
            if(block instanceof Turret){
                float value = 0f;
                try{ value = TurretWeapon.of(block).bullet.damage; }catch(Exception ignored){}
                weaponDamage = value;
            }else{
                weaponDamage = 0f;
            }
            return stat -> switch(stat.name){
                case "damage", "bulletDamage" -> weaponDamage * combat;
                case "reload" -> {
                    if(block instanceof ReloadTurret turret){
                        //reload is displayed as shots/second; the level shortens reload time,
                        //so the rate grows with the tempo factor
                        float rate = 60f / turret.reload;
                        yield rate * (ModuleLevels.tempo(next) - ModuleLevels.tempo(level));
                    }
                    yield 0f;
                }
                default -> 0f;
            };
        }
        return stat -> switch(stat.name){
            case "damage", "bulletDamage" -> block instanceof ShockwaveTower shock ? shock.bulletDamage * combat
                : block instanceof PointDefenseTurret point ? point.bulletDamage * combat
                : block instanceof TractorBeamTurret tractor ? tractor.damage * combat : 0f;
            case "repairSpeed" -> block instanceof RepairTower tower ? tower.healAmount * 60f * combat : 0f;
            case "reload" -> block instanceof MendProjector mend ? mend.reload * tempo : 0f;
            default -> 0f;
        };
    }

    /** @return current-level multipliers applied to the displayed stat values. */
    private arc.func.Floatf<Stat> statScales(Entry entry){
        int level = ModuleLevels.level(entry.key);
        float production = ModuleLevels.production(level);
        float combat = ModuleLevels.combat(level);
        float capacity = ModuleLevels.capacity(level);
        if(entry.category == Category.mining){
            return stat -> switch(stat.name){
                case "drillSpeed" -> production;
                case "itemCapacity", "liquidCapacity" -> capacity;
                default -> 1f;
            };
        }
        if(entry.category == Category.hull){
            return stat -> switch(stat.name){
                case "health", "shieldHealth", "lightningDamage" -> combat;
                default -> 1f;
            };
        }
        if(entry.category == Category.weapon){
            return stat -> switch(stat.name){
                case "damage", "bulletDamage" -> combat;
                case "reload" -> ModuleLevels.tempo(level);
                case "itemCapacity", "ammoCapacity", "liquidCapacity" -> capacity;
                default -> 1f;
            };
        }
        return stat -> switch(stat.name){
            case "damage", "bulletDamage", "repairSpeed", "shieldHealth", "health" -> combat;
            case "itemCapacity", "ammoCapacity", "liquidCapacity" -> capacity;
            case "reload" -> ModuleLevels.tempo(level);
            default -> 1f;
        };
    }

    private String description(Entry entry){
        String text = entry.block == null ? null : entry.block.description;
        return text == null || text.isEmpty() ? Core.bundle.get("research.detail.none") : text;
    }

    /** @return the next-level gain of the module's main attribute. */
    private static String gainText(Entry entry){
        int level = ModuleLevels.level(entry.key);
        int next = level + 1;
        float factor;
        String attribute;
        switch(entry.category){
            case mining -> { factor = ModuleLevels.production(next) / ModuleLevels.production(level); attribute = "Mineração"; }
            case weapon -> { factor = ModuleLevels.combat(next) / ModuleLevels.combat(level); attribute = "Dano"; }
            case hull -> { factor = ModuleLevels.combat(next) / ModuleLevels.combat(level); attribute = "Vida"; }
            default -> { factor = ModuleLevels.combat(next) / ModuleLevels.combat(level); attribute = "Suporte"; }
        }
        return "+" + Mathf.round((factor - 1f) * 100f) + "% " + attribute;
    }

    /** @return the full amount with a dot every three digits: 70.200. */
    static String full(int amount){
        String digits = String.valueOf(Math.abs(amount));
        StringBuilder out = new StringBuilder();
        for(int i = 0; i < digits.length(); i++){
            if(i > 0 && (digits.length() - i) % 3 == 0) out.append('.');
            out.append(digits.charAt(i));
        }
        return out.toString();
    }

    /** Adds the required items directly inside the upgrade box, without a second frame. */
    private void addRequirements(Table table, Entry entry){
        table.add("@research.detail.requirements").style(Styles.outlineLabel).color(cyan).left().row();
        ItemSeq cost = cost(entry);
        if(cost.total == 0){
            table.add("@research.detail.none").color(Color.lightGray).left().row();
            return;
        }
        for(ItemStack stack : cost){
            //one left-aligned label keeps the icon and value together at the start of the row
            Label name = new Label(stack.item.emoji() + " " + stack.item.localizedName + " x" + full(stack.amount));
            name.setFontScale(0.85f);
            name.setAlignment(Align.left);
            name.setWrap(true);
            name.setWidth(DesktopLayout.active() ? Math.max(180f, contentWidth - 80f) : Math.min(180f, contentWidth - 40f));
            table.add(name).color(Color.lightGray).left().growX().row();
        }
    }

    private String stats(Entry entry){
        if(entry.block == null){
            for(WeaponModules.Group group : WeaponModules.groups()){
                for(WeaponModules.Definition definition : group.tiers){
                    if(definition == null) continue;
                    return "Reload " + Mathf.round(definition.weapon.reload * 10f) / 10f + "s"
                        + " · Range " + Mathf.round(definition.weapon.range() / tilesize);
                }
            }
            return Core.bundle.get("research.detail.none");
        }
        Block block = entry.block;
        return block.size + "x" + block.size
            + " · " + UI.formatTime(block.buildTime)
            + " · HP " + Mathf.round(block.health);
    }

    /** Shared bar/percentage block: the label is centred over the fill in every card. */
    private Stack resourceMeter(Entry entry){
        Stack meter = new Stack();
        meter.touchable = Touchable.disabled;
        meter.add(new Bar(
            () -> "",
            () -> cyan,
            () -> ModuleLevels.affordability(cost(entry))
        ));
        Label percent = new Label(() -> Mathf.round(ModuleLevels.affordability(cost(entry)) * 100f) + "%");
        percent.setStyle(Styles.outlineLabel);
        percent.setAlignment(Align.center);
        percent.setFontScale(0.8f);
        percent.setColor(Color.white);
        meter.add(percent);
        return meter;
    }

    /** @return a background with a thick rectangular outline in the given colour. Shared with the
     * construction evolution dialog so both screens frame their cards the same way. */
    static Drawable framed(Drawable base, Color color){
        return new BaseDrawable(){
            @Override
            public void draw(float x, float y, float width, float height){
                base.draw(x, y, width, height);
                Lines.stroke(3f, color);
                Lines.rect(x + 1f, y + 1f, width - 2f, height - 2f);
                Draw.reset();
            }
        };
    }

    private ItemSeq cost(Entry entry){
        return ModuleLevels.cost(entry.block, ModuleLevels.level(entry.key) + 1);
    }
}
