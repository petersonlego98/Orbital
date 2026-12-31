import arc.Core;
import arc.graphics.Texture;
import arc.graphics.g2d.*;
import orbital.Vars;
import orbital.gen.*;
import orbital.graphics.FounderLivery;
import orbital.service.FounderInventory.Status;
import java.util.Arrays;

/** Run in an isolated app_process with the installed base.apk. No GL or player storage. */
public class FounderParity extends Batch{
    int calls;
    protected void draw(Texture t, float[] vertices, int offset, int count){ calls++; }
    protected void draw(TextureRegion r, float x,float y,float ox,float oy,float w,float h,float rot){ calls++; }
    protected void flush(){}

    static class Pilot extends Player{
        Pilot(Unit u){ unit = u; }
    }
    static float[] snapshot(Unit u){
        return new float[]{u.health,u.maxHealth,u.shield,u.armor,u.hitSize,u.elevation,u.x,u.y,u.rotation,
            u.vel.x,u.vel.y,u.drag,u.damageMultiplier,u.reloadMultiplier,u.speedMultiplier,u.healthMultiplier};
    }
    public static void main(String[] args){
        FounderParity batch = new FounderParity();
        Core.batch = batch;
        Core.atlas = new TextureAtlas(){
            { white = new AtlasRegion(); }
        };
        Vars.content = new orbital.core.ContentLoader();
        Unit u = UnitEntity.create();
        u.spawnedByCore = true;
        u.elevation = 1;
        u.hitSize = 11;
        u.health = 75;
        u.maxHealth = 100;
        u.shield = 15;
        u.armor = 3;
        u.vel.set(2,3);
        u.rotation = 45;
        Vars.player = new Pilot(u);
        float[] before = snapshot(u);
        long[][] times = new long[2][9];
        for(int pass=0; pass<30; pass++){
            boolean on = pass%2==1;
            int id = FounderLivery.session.reset();
            if(on) FounderLivery.session.receive(id, Status.entitled);
            batch.calls = 0;
            long start = System.nanoTime();
            for(int i=0;i<20000;i++) FounderLivery.paint(u);
            long elapsed = System.nanoTime()-start;
            if(pass>=12) times[pass%2][pass/2-6] = elapsed/20000;
            if(batch.calls != (on ? 80000 : 0) || !Arrays.equals(before,snapshot(u))) throw new AssertionError("pass "+pass);
        }
        for(long[] samples : times) Arrays.sort(samples);
        System.out.println("median ns/paint off="+times[0][4]+" on="+times[1][4]);
        batch.calls = 0;
        Vars.player = new Pilot(UnitEntity.create());
        FounderLivery.paint(u);
        Vars.player = new Pilot(u);
        u.elevation = 0;
        FounderLivery.paint(u);
        u.elevation = 1;
        u.dead = true;
        FounderLivery.paint(u);
        u.dead = false;
        u.spawnedByCore = false;
        FounderLivery.paint(u);
        u.spawnedByCore = true;
        int id = FounderLivery.session.reset();
        FounderLivery.session.receive(id, Status.entitled);
        FounderLivery.session.receive(id, Status.serverError);
        FounderLivery.paint(u);
        if(batch.calls != 0 || !Arrays.equals(before,snapshot(u))) throw new AssertionError("visibility");
        System.out.println("PASS parity and visibility");
    }
}
