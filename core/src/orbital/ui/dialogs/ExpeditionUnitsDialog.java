package orbital.ui.dialogs;

import arc.*;
import arc.func.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.ui.*;

/** Menu shown before entering the expedition: one toggle per available aerial unit type. */
public class ExpeditionUnitsDialog extends BaseDialog{
    private final Seq<UnitType> selected = new Seq<>();

    public ExpeditionUnitsDialog(Cons<Seq<UnitType>> onConfirm){
        super("Unidades da expedição");
        ExpeditionRoster.init();
        Seq<ExpeditionRoster.Entry> entries = ExpeditionRoster.available();
        float width = Math.min(520f, Core.graphics.getWidth() / Scl.scl(1f) - 48f);

        Table list = new Table();
        list.top().left();
        if(entries.isEmpty()){
            list.add("Nenhuma unidade aérea construída disponível nesta expedição.")
                .wrap().width(width - 24f).color(Color.lightGray).left().pad(14f);
        }else{
            list.add("Escolha até uma unidade de cada tipo. Os módulos equipados viajam com elas.")
                .wrap().width(width - 24f).color(Color.lightGray).left().pad(8f).row();
            for(ExpeditionRoster.Entry entry : entries){
                UnitType type = entry.type;
                list.table(Styles.grayPanel, row -> {
                    row.left().margin(8f);
                    row.image(type.uiIcon).size(44f).padRight(10f).scaling(Scaling.fit);
                    Table info = new Table();
                    info.left();
                    info.add(type.localizedName + (entry.count > 1 ? "  ×" + entry.count : ""))
                        .style(Styles.outlineLabel).left().row();
                    info.add(entry.count > 1 ? "1 de " + entry.count + " cópias disponível" : "Disponível")
                        .color(Color.lightGray).left();
                    row.add(info).growX().left();
                    TextButton toggle = row.button("", Styles.flatToggleMenut, () -> {
                        if(selected.contains(type, true)) selected.remove(type, true);
                        else selected.add(type);
                    }).size(150f, 46f).get();
                    toggle.update(() -> toggle.setText(selected.contains(type, true) ? "Selecionada" : "Selecionar"));
                }).growX().pad(4f).row();
            }
        }

        ScrollPane pane = new ScrollPane(list);
        pane.setFadeScrollBars(false);
        cont.add(pane).width(width).height(Math.min(420f, Math.max(180f, entries.size * 68f + 80f))).growY().row();

        buttons.defaults().size(200f, 54f).pad(4f);
        buttons.button("Cancelar", Icon.cancel, this::hide).row();
        buttons.button(entries.isEmpty() ? "Entrar sem unidades" : "Confirmar", Icon.ok, () -> {
            hide();
            onConfirm.get(selected);
        });
        addCloseListener();
    }
}
