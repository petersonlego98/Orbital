package orbital.game;

import arc.Core;
import orbital.content.Blocks;
import orbital.game.SectorContracts.*;
import orbital.gen.Building;
import orbital.type.Sector;
import orbital.world.blocks.storage.CoreBlock.CoreBuild;
import static orbital.Vars.*;

/** Game-thread operations on the current command's local core only. */
public final class ContractBoard{
    private final Sector sector;
    private final Building command;
    private final SectorContracts book;

    public ContractBoard(Sector sector, Building command){
        this.sector = sector;
        this.command = command;
        if(sector.info.contracts == null) sector.info.contracts = new SectorContracts();
        book = sector.info.contracts;
    }

    public boolean usable(){
        return state.isCampaign() && !state.isEditor() && !net.active() && sector.isBeingPlayed()
            && sector.info.contracts == book && book.valid() && command != null && command.isValid()
            && command.team == state.rules.defaultTeam && (command.block == Blocks.colonyCommand || command.block == Blocks.orbitalCommand)
            && core() != null;
    }

    private CoreBuild core(){
        return state.rules.defaultTeam.core();
    }

    public Progress progress(LocalContract offer){
        return book.get(offer);
    }

    public int stock(LocalContract offer){
        return core() == null ? 0 : core().items.get(offer.input());
    }

    public int space(LocalContract offer, boolean refund){
        return core() == null ? 0 : Math.max(0, core().storageCapacity - core().items.get(refund ? offer.input() : offer.output()));
    }

    /** Latch an observed expiry even if the device clock later moves backwards. */
    public void expire(long now){
        if(!usable()) return;
        boolean changed = false;
        for(LocalContract offer : LocalContract.values()){
            Progress p = progress(offer);
            if(!p.expired && p.status(offer, now) == Status.expired){
                p.expired = true;
                changed = true;
            }
        }
        if(changed) persist();
    }

    public boolean accept(LocalContract offer, long now){
        if(!usable() || now <= 0 || now > Long.MAX_VALUE - offer.duration()) return false;
        Progress p = progress(offer);
        if(p.started != 0) return false;
        p.started = now;
        if(!persist()) return false;
        arc.Events.fire(EventType.FunnelEvent.contractAccepted);
        return true;
    }

    public boolean deliver(LocalContract offer, int amount, long now){
        if(!usable()) return false;
        expire(now);
        Progress p = progress(offer);
        if(p.status(offer, now) != Status.active || now < p.started || amount <= 0 ||
            amount > offer.goal - p.delivered || amount > stock(offer)) return false;
        core().items.remove(offer.input(), amount);
        p.delivered += amount;
        if(!persist()) return false;
        if(p.delivered == offer.goal) arc.Events.fire(EventType.FunnelEvent.contractCompleted);
        return true;
    }

    public boolean claim(LocalContract offer){
        if(!usable()) return false;
        Progress p = progress(offer);
        if(p.claimed || p.delivered != offer.goal || space(offer, false) < offer.reward) return false;
        p.claimed = true;
        core().items.add(offer.output(), offer.reward);
        if(!persist()) return false;
        arc.Events.fire(EventType.FunnelEvent.contractClaimed);
        return true;
    }

    public boolean recover(LocalContract offer, long now){
        if(!usable()) return false;
        Progress p = progress(offer);
        if(p.status(offer, now) != Status.expired) return false;
        int refund = Math.min(space(offer, true), p.delivered);
        if(refund == 0 && p.delivered > 0) return false;
        p.expired = true;
        if(refund > 0) core().items.add(offer.input(), refund);
        p.delivered -= refund;
        if(p.delivered == 0){
            p.started = 0;
            p.expired = false;
        }
        return persist();
    }

    private boolean persist(){
        sector.info.items.clear();
        sector.info.items.add(core().items);
        sector.saveInfo();
        Core.settings.forceSave();
        return true;
    }
}
