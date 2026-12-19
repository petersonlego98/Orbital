package orbital.game;

import arc.Core;
import android.util.Log;
import orbital.content.*;
import orbital.io.SaveIO;
import orbital.type.Sector;
import static orbital.Vars.*;

/** Test APK only. Execute one checkpoint per cold start, on the game thread. */
public final class FreightCheckpoint{
    private static final String tag = "OrbitalFreightTest";

    public static void run(android.app.Activity activity){
        if(!activity.getPackageName().equals("com.orbital.peterson.freighttest")) return;
        String step = activity.getIntent().getStringExtra("checkpoint");
        if(step == null) return;
        Rules previous = state.rules;
        try{
            Sector a = Planets.lumen.sectors.get(0), b = Planets.lumen.sectors.get(1);
            state.rules = new Rules();
            if(step.equals("init") || step.startsWith("ui-")){
                Planets.lumen.unlock();
                create(b, 100);
                create(a, 1000);
            }
            state.rules.sector = a;
            a.loadInfo();
            b.loadInfo();
            if(!a.hasBase() || !b.hasBase()) throw new IllegalStateException("Missing test saves");
            int global = GlobalInventory.items().get(Items.copper);
            switch(step){
                case "init", "inspect" -> {}
                case "ui-route", "ui-empty" -> {
                    if(step.equals("ui-empty")){
                        a.info.freightFuel = 0;
                        a.info.freightRefill = System.currentTimeMillis();
                        a.saveInfo();
                    }
                    FreightUiCheckpoint.open(state.rules, a, b, false);
                }
                case "ui-return", "ui-full" -> {
                    if(!FreightNetwork.send(a, b, Items.copper, 300, 0)) throw new IllegalStateException("Send refused");
                    b.info.storageCapacity = 150;
                    b.saveInfo();
                    a.info.freight.departure = System.currentTimeMillis() - 16000;
                    a.info.freight.arrival = a.info.freight.departure + 15000;
                    a.saveInfo();
                    Team.sharded.core().items.set(Items.copper, 700);
                    FreightUiCheckpoint.open(state.rules, a, b, step.equals("ui-full"));
                }
                case "send" -> {
                    if(!FreightNetwork.send(a, b, Items.copper, 300, 0)) throw new IllegalStateException("Send refused: hub="
                        + a.info.colonyHub + " visible=" + Planets.lumen.unlocked() + " capacity=" + b.info.storageCapacity
                        + " connected=" + FreightNetwork.connected(a) + "/" + FreightNetwork.connected(b));
                }
                case "credit" -> {
                    FreightTrip trip = a.info.freight;
                    if(trip == null || FreightRecovery.settled(a, trip)) throw new IllegalStateException("No pending cargo");
                    // Interrupt exactly between destination persistence and clearing the source.
                    FreightRecovery.credit(b, trip, Items.copper);
                }
                case "retry" -> FreightNetwork.deliver(a, Long.MAX_VALUE);
                case "block" -> {
                    b.info.storageCapacity = b.info.items.get(Items.copper);
                    b.saveInfo();
                    FreightNetwork.deliver(a, Long.MAX_VALUE);
                }
                case "return" -> {
                    if(!FreightRecovery.returnCargo(a, a.info.freight, Long.MAX_VALUE)) throw new IllegalStateException("Return refused");
                }
                default -> throw new IllegalArgumentException(step);
            }
            Core.settings.forceSave();
            FreightTrip pending = a.info.freight;
            int transit = pending == null || FreightRecovery.settled(a, pending) ? 0 : pending.amount;
            int source = a.info.items.get(Items.copper), target = b.info.items.get(Items.copper);
            Log.i(tag, "fuel=" + FreightFuel.available(a.info, System.currentTimeMillis()) + " corridor=" + FreightCorridor.built(a, b)
                + " route=" + (pending == null ? "-" : pending.route + "/" + pending.distance + "/" + pending.fuel));
            if(source + target + transit != 1100 - (FreightCorridor.built(a, b) ? FreightCorridor.price : 0) || global != GlobalInventory.items().get(Items.copper)){
                throw new IllegalStateException("Balance mismatch " + source + "/" + transit + "/" + target);
            }
            Log.i(tag, step + " " + source + "/" + transit + "/" + target + " pending=" + (pending != null)
                + " global=" + global + " receipts=" + (b.info.freightReceipts == null ? 0 : b.info.freightReceipts.size));
        }catch(Throwable error){
            Log.e(tag, step + " failed", error);
        }finally{
            state.rules = previous;
        }
    }

    private static void create(Sector sector, int amount){
        state.rules.sector = sector;
        world.resize(32, 32);
        world.beginMapLoad();
        world.tiles.fill();
        world.endMapLoad();
        world.tile(6, 6).setBlock(Blocks.coreShard, Team.sharded);
        world.tile(20, 20).setBlock(Blocks.colonyCommand, Team.sharded);
        Team.sharded.core().items.clear();
        Team.sharded.core().items.add(Items.copper, amount);
        var file = control.saves.getSectorFile(sector);
        SaveIO.save(file);
        control.saves.attachRestoredSector(sector, SaveIO.getMeta(file));
        // The test world is saved from the menu, before the first Teams.updateTeamStats tick.
        sector.info.colonyHub = world.tile(20, 20).block() == Blocks.colonyCommand;
        sector.info.storageCapacity = Blocks.coreShard.itemCapacity;
        sector.saveInfo();
    }
}
