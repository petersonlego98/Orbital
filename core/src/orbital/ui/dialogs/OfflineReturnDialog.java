package orbital.ui.dialogs;

import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import orbital.core.*;
import orbital.game.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;

import static orbital.Vars.*;

/** Report shown once after launch when offline work completed while the game was closed. */
public class OfflineReturnDialog extends BaseDialog{
    private final Label summary = new Label("", Styles.outlineLabel);
    private final Label capNote = new Label("", Styles.outlineLabel);
    private final Table producedItems = new Table();

    public OfflineReturnDialog(){
        super("Bem-vindo de volta, comandante!");
        addCloseButton();

        Table in = new Table();
        in.margin(12f).top();
        //left-aligned wrapped labels inside centered cells: center-aligned wrapped
        //labels get their words spread across the full width by the label layout
        in.add("Sua colônia evoluiu enquanto você esteve fora!")
            .width(520f).wrap().align(Align.left).center();
        in.row();
        in.add(summary).width(520f).wrap().padTop(14f).align(Align.left).center();
        in.row();
        in.add(capNote).width(520f).wrap().padTop(4f).align(Align.left).center();
        in.row();
        in.table(Styles.black6, t -> {
            t.margin(10f).left();
            t.add("Produção das colônias").color(Pal.accent).left();
            t.row();
            t.add(producedItems).left().padTop(6f);
        }).width(520f).padTop(14f).left();

        ScrollPane pane = new ScrollPane(in);
        pane.setFadeScrollBars(false);
        cont.add(pane).grow();
    }

    /** Fills the report from the last offline pass and shows the dialog. */
    public void display(OfflineProgression.Report report){
        summary.setText("Ausente por " + formatDuration(report.absentMillis)
            + " — creditado: " + formatDuration(report.creditedMillis)
            + "\nArtefatos pesquisados: " + report.artifactsCompleted
            + "\nUpgrades de módulo concluídos: " + report.moduleUpgradesCompleted);
        capNote.setText(report.creditedMillis < report.absentMillis
            ? "Produção limitada ao teto offline atual. Suba o nível dos módulos para aumentar o teto."
            : "Todo o tempo ausente foi creditado.");

        producedItems.clear();
        producedItems.top().left();
        if(report.itemsProduced.total <= 0){
            producedItems.add("Nada foi produzido desta vez.").color(Color.lightGray).left();
        }else{
            int i = 0;
            for(ItemStack stack : report.itemsProduced){
                //each pair is its own cell: putting icons and amounts directly in the same
                //table let the fixed-width report squeeze the cells and overlap the numbers
                Table entry = new Table();
                entry.image(stack.item.uiIcon).size(28f).padRight(4f);
                entry.add(UI.formatAmount(stack.amount)).color(Color.lightGray);
                producedItems.add(entry).padRight(10f);
                if(++i % 4 == 0) producedItems.row();
            }
        }
        show();
    }

    private static String formatDuration(long millis){
        long hours = millis / 3_600_000L;
        long minutes = (millis % 3_600_000L) / 60_000L;
        if(hours >= 24L) return (hours / 24L) + "d " + (hours % 24L) + "h";
        return hours > 0L ? hours + "h " + minutes + "min" : Math.max(1L, minutes) + "min";
    }
}
