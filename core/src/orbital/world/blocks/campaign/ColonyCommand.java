package orbital.world.blocks.campaign;

import arc.graphics.g2d.*;
import arc.util.*;
import orbital.content.*;
import orbital.game.*;
import orbital.graphics.*;
import orbital.gen.Building;
import orbital.type.*;
import orbital.ui.dialogs.*;
import orbital.world.*;
import static orbital.Vars.*;

public class ColonyCommand extends Block{
    public final boolean global;

    public ColonyCommand(String name, boolean global){
        super(name);
        this.global = global;
        size = global ? 7 : 5;
        solid = consumesTap = alwaysUnlocked = true;
        destructible = true; // Attach CommandBuild for taps, ownership and persistence.
        requirements(Category.effect, ItemStack.with(Items.copper, global ? 900 : 350,
            Items.lead, global ? 600 : 200, Items.silicon, global ? 450 : 120));
        buildType = CommandBuild::new;
    }

    @Override public boolean canPlaceOn(Tile tile, Team team, int rotation){
        Sector s = state.getSector();
        return state.isCampaign() && !net.active() && s != null && s.id == s.planet.startSector &&
            FreightNetwork.colonizable(s) && (!global || s.planet == Planets.qatia) &&
            !team.data().buildings.contains(b -> b.block == this);
    }

    @Override public void loadIcon(){
        super.loadIcon();
        Block base = global ? Blocks.coreNucleus : Blocks.coreFoundation;
        fullIcon = base.fullIcon;
        uiIcon = base.uiIcon;
    }

    @Override public void load(){
        super.load();
        region = (global ? Blocks.coreNucleus : Blocks.coreFoundation).fullIcon;
    }

    public void drawStation(float x, float y, float scale, float angle){
        Draw.rect(region, x, y, size * tilesize * scale, size * tilesize * scale);
        Draw.color(global ? Pal.accent : Pal.engine);
        Lines.stroke(0.7f * scale);
        float radius = size * 2f * scale;
        Lines.circle(x, y, radius);
        Fill.circle(x + arc.math.Mathf.cosDeg(angle) * radius, y + arc.math.Mathf.sinDeg(angle) * radius, 1.6f * scale);
        Draw.reset();
    }

    public class CommandBuild extends Building{
        @Override public void tapped(){
            if(state.isCampaign() && !net.active() && team == state.rules.defaultTeam){
                new ColonyDialog(this, global).show();
            }
        }

        @Override public void draw(){
            drawStation(x, y, 1f, Time.time);
        }
    }
}
