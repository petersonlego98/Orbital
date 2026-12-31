package orbital.ui.dialogs;

import orbital.game.moba.*;
import orbital.game.moba.MobaMatch.Champion;
import java.util.function.IntConsumer;
import static orbital.game.moba.MobaCommand.Action.*;

final class MobaPlayerDialogs{
    private MobaPlayerDialogs(){}

    static void choose(IntConsumer start, Runnable online){
        BaseDialog dialog = new BaseDialog("MOBA 5x5");
        dialog.cont.pane(list -> {
            list.defaults().width(340f).height(54f).pad(3f);
            String[] units = MobaMatch.defaultBlue();
            for(int i = 0; i < units.length; i++){
                int slot = i;
                var def = MobaRoster.champion(units[i]);
                list.button(def.label() + "  ·  " + def.role, () -> {
                    dialog.hide();
                    start.accept(slot);
                }).row();
            }
            list.button("Online EOS", () -> { dialog.hide(); online.run(); }).row();
            list.button("Observar partida automática", () -> {
                dialog.hide();
                start.accept(-1);
            }).row();
        });
        dialog.addCloseButton();
        dialog.show();
    }

    static void upgrades(MobaMatch match, Champion c, java.util.function.Predicate<MobaCommand> submit){
        BaseDialog dialog = new BaseDialog("Evolução e reforços");
        dialog.cont.pane(list -> {
            list.defaults().width(340f).height(48f).pad(3f);
            list.add("Pontos disponíveis  " + c.skillPoints).row();
            String[] abilities = {"Q  Golpe", "W  Investida", "E  Proteção", "R  Fúria"};
            for(int i = 0; i < abilities.length; i++){
                int slot = i, rank = c.abilityRank[i];
                int required = rank < MobaRoster.abilityMaxRank[i] ? MobaRoster.abilityLevel[i][rank] : Integer.MAX_VALUE;
                String hint = required == Integer.MAX_VALUE ? "máx." : "nível " + required;
                list.button(abilities[i] + "  ·  " + rank + "  ·  " + hint, () -> {
                    if(submit.test(MobaCommand.use(learn, slot, 0))) dialog.hide();
                }).disabled(c.skillPoints == 0 || c.level < required).row();
            }
            list.add("Reforços T5  " + match.capturedCount(c.team)).row();
            String[] lanes = {"Superior", "Central", "Inferior"};
            for(int i = 0; i < lanes.length; i++){
                int lane = i;
                list.button(lanes[i], () -> {
                    if(submit.test(MobaCommand.use(deploy, lane, 0))) dialog.hide();
                }).disabled(match.capturedCount(c.team) == 0).row();
            }
        });
        dialog.addCloseButton();
        dialog.show();
    }

    static void shop(MobaMatch match, Champion c, java.util.function.Predicate<MobaCommand> submit){
        BaseDialog dialog = new BaseDialog("Loja  ·  " + (int)c.gold + " ouro");
        dialog.cont.pane(list -> {
            boolean full = c.items.size() >= MobaRoster.itemSlots;
            list.add(!match.atFountain(c) ? "Volte à fonte para comprar" : full ? "Inventário cheio" :
                "Equipamentos  " + c.items.size() + "/" + MobaRoster.itemSlots).pad(6f).row();
            for(int i = 0; i < MobaRoster.items.length; i++){
                int index = i;
                var it = MobaRoster.items[i];
                String stats = (it.hp > 0 ? "+" + (int)it.hp + " vida  " : "")
                    + (it.damage > 0 ? "+" + (int)it.damage + "% dano  " : "")
                    + (it.armor > 0 ? "+" + (int)it.armor + " defesa  " : "")
                    + (it.attackSpeed > 0 ? "+" + Math.round(it.attackSpeed * 100) + "% velocidade de ataque" : "");
                list.button(it.name + "  ·  " + it.cost + "\n" + stats, () -> {
                    if(submit.test(MobaCommand.use(buy, index, 0))) dialog.hide();
                }).size(380f, 68f).pad(3f).disabled(full || !match.atFountain(c) || c.gold < it.cost).row();
            }
        });
        dialog.addCloseButton();
        dialog.show();
    }
}
