package orbital.world.blocks.units;

import arc.math.*;
import arc.math.geom.*;
import arc.util.*;
import orbital.annotations.Annotations.*;
import orbital.gen.*;
import orbital.world.*;
import orbital.world.blocks.payloads.*;
import orbital.world.meta.*;

import static orbital.Vars.*;

public class UnitBlock extends PayloadBlock{

    public UnitBlock(String name){
        super(name);
        group = BlockGroup.units;
        outputsPayload = true;
        rotate = true;
        update = true;
        solid = true;
    }

    @Remote(called = Loc.server)
    public static void unitBlockSpawn(Tile tile){
        if(tile == null || !(tile.build instanceof UnitBuild build)) return;
        build.spawned();
    }

    public class UnitBuild extends PayloadBlockBuild<UnitPayload>{
        public float progress, time, speedScl;

        public void spawned(){
            progress = 0f;
            payload = null;
        }

        /**
         * Same motion as {@link PayloadBlockBuild#moveOutPayload}, with two exits that the base
         * version lacked: a flying hull leaves over any building in front (it never touches the
         * ground), and a payload block in front that refuses this unit - another factory, an
         * enemy block, a reconstructor without an upgrade for it - no longer holds the unit
         * forever: it is dumped beside it instead when the tile allows.
         */
        @Override
        public void moveOutPayload(){
            if(payload == null) return;

            updatePayload();

            Vec2 dest = Tmp.v1.trns(rotdeg(), size * tilesize/2f);

            payRotation = Angles.moveToward(payRotation, rotdeg(), payloadRotateSpeed * delta());
            payVector.approach(dest, payloadSpeed * delta());

            Building front = front();
            boolean flying = payload.unit != null && payload.unit.type != null && payload.unit.type.flying;
            boolean canDump = flying || front == null || !front.tile.solid();
            boolean canMove = front != null && front.team == team && (front.block.outputsPayload || front.block.acceptsPayload);

            if(canDump && !canMove){
                PayloadBlock.pushOutput(payload, 1f - (payVector.dst(dest) / (size * tilesize / 2f)));
            }

            if(payVector.within(dest, 0.001f)){
                payVector.clamp(-size * tilesize / 2f, -size * tilesize / 2f, size * tilesize / 2f, size * tilesize / 2f);

                if(canMove && movePayload(payload)){
                    payload = null;
                }else if(canDump){
                    dumpPayload();
                }
            }
        }

        @Override
        public void dumpPayload(){
            if(payload.dump()){
                Call.unitBlockSpawn(tile);
            }
        }
    }
}
