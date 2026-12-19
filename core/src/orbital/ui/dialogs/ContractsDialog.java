package orbital.ui.dialogs;

import arc.Core;
import arc.func.Boolp;
import arc.scene.ui.layout.Table;
import orbital.game.*;
import orbital.game.SectorContracts.*;
import orbital.ui.Styles;
import static orbital.Vars.*;

final class ContractsDialog extends BaseDialog{
    private final ContractBoard board;
    private long refreshAt;

    ContractsDialog(ContractBoard board){
        super("@contracts.title");
        this.board = board;
        addCloseButton();
        rebuild();
        update(() -> {
            long now = System.currentTimeMillis();
            if(now >= refreshAt || now < refreshAt - 1000){
                refreshAt = now + 1000;
                if(!board.usable()){
                    hide();
                    return;
                }
                for(LocalContract offer : LocalContract.values()){
                    Progress p = board.progress(offer);
                    if(!p.expired && p.status(offer, now) == Status.expired){
                        rebuild();
                        break;
                    }
                }
            }
        });
    }

    private void rebuild(){
        long now = System.currentTimeMillis();
        board.expire(now);
        cont.clearChildren();
        cont.pane(t -> {
            t.add("@contracts.help").width(530f).wrap().padBottom(8f).row();
            for(LocalContract offer : LocalContract.values()){
                t.table(Styles.black5, card -> card(card, offer, now)).width(530f).padBottom(6f).row();
            }
        }).grow();
    }

    private void card(Table card, LocalContract offer, long now){
        Progress p = board.progress(offer);
        Status status = p.status(offer, now);
        String input = offer.input().localizedName;
        String payout = offer.reward + " × " + offer.output().localizedName;
        card.margin(10f);
        card.table(info -> {
            info.defaults().left().width(320f).padBottom(3f);
            info.add("[accent]" + Core.bundle.get("contracts." + offer.name()) + "[]").row();
            info.add(input + "  " + p.delivered + " / " + offer.goal).row();
            info.add(Core.bundle.format("contracts.reward", payout)).row();
            info.label(() -> detail(offer, p, status)).wrap().row();
        }).left().growX();
        card.table(actions -> {
            actions.defaults().width(175f).height(48f).pad(2f);
            switch(status){
                case available -> actions.button("@contracts.accept", () -> run(() -> board.accept(offer, System.currentTimeMillis())));
                case active -> {
                    int left = offer.goal - p.delivered;
                    int part = Math.min(50, left);
                    actions.button(Core.bundle.format("contracts.give", part), () -> confirm(offer, part))
                        .disabled(b -> board.stock(offer) < part).row();
                    if(left > part){
                        actions.button("@contracts.finish", () -> confirm(offer, left)).disabled(b -> board.stock(offer) < left);
                    }
                }
                case ready -> actions.button("@contracts.claim", () -> run(() -> board.claim(offer)))
                    .disabled(b -> board.space(offer, false) < offer.reward);
                case expired -> actions.button(p.delivered == 0 ? "@contracts.reset" : "@contracts.recover",
                    () -> run(() -> board.recover(offer, System.currentTimeMillis())))
                    .disabled(b -> p.delivered > 0 && board.space(offer, true) == 0);
                case claimed -> actions.add("@contracts.claimed");
            }
        });
    }

    private String detail(LocalContract offer, Progress p, Status status){
        return switch(status){
            case available -> Core.bundle.format("contracts.duration", offer.minutes >= 60 ? offer.minutes / 60 + " h" : offer.minutes + " min");
            case active -> {
                long now = System.currentTimeMillis();
                if(now < p.started) yield Core.bundle.get("contracts.clock");
                long seconds = Math.max(0, (p.started + offer.duration() - now + 999) / 1000);
                yield Core.bundle.format("contracts.remaining", seconds / 3600, seconds / 60 % 60, seconds % 60, board.stock(offer));
            }
            case ready -> {
                int missing = offer.reward - board.space(offer, false);
                yield missing > 0 ? Core.bundle.format("contracts.space", missing, offer.output().localizedName)
                    : Core.bundle.get("contracts.ready");
            }
            case expired -> p.delivered > 0 && board.space(offer, true) == 0
                ? Core.bundle.format("contracts.space", p.delivered, offer.input().localizedName)
                : Core.bundle.get("contracts.expired");
            case claimed -> Core.bundle.get("contracts.done");
        };
    }

    private void confirm(LocalContract offer, int amount){
        ui.showConfirm(Core.bundle.format("contracts.confirm", amount, offer.input().localizedName,
            Core.bundle.get("contracts." + offer.name())), () -> run(() -> board.deliver(offer, amount, System.currentTimeMillis())));
    }

    private void run(Boolp action){
        if(!action.get()) ui.showInfo("@contracts.failed");
        if(board.usable()) rebuild();
        else hide();
    }
}
