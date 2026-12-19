package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.Seq;
import arc.util.Align;
import arc.util.Strings;
import orbital.core.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.type.*;
import orbital.ui.*;

import static orbital.Vars.*;

/** Entry screen for the timed asteroid expedition on Gier. */
public class ExpeditionDialog extends BaseDialog{
    private final Label status = new Label("", Styles.outlineLabel);
    private final Label timer = new Label("", Styles.outlineLabel);
    private final Table globalItems = new Table();
    private final Table cargoItems = new Table();
    private final Table artifactItems = new Table();
    private final Label artifactStatus = new Label("", Styles.outlineLabel);

    @Override
    public Dialog show(){
        return ExpeditionClock.checkAccess() ? super.show() : this;
    }

    public ExpeditionDialog(){
        super("Expedição asteroidária");
        //Wide (x86/desktop) screens fit all five buttons on one row, wide enough that no label
        //wraps ("Entrar na expedição" used to break in two inside a 220-unit button). Narrow
        //phones keep three buttons on the first row and cap the width so the row still fits.
        float lw = Core.graphics.getWidth() / Scl.scl(1f);
        boolean oneRow = lw >= 5f * (280f + 8f) + 24f;
        float bw = oneRow ? 280f : Math.min(220f, (lw - 24f) / 3f);
        float cw = Math.min(520f, lw - 64f);
        addCloseButton(bw);

        int minutes = (int)(ExpeditionClock.durationMillis() / 60_000L);

        //Keep the copy inside a scrollable pane: on a short landscape screen the raw content
        //used to overflow over the title and over the button row.
        Table in = new Table();
        in.margin(12f);

        in.add("Uma janela de " + minutes + " minutos em tempo real em Gier. O prazo continua correndo com o jogo fechado; quando ele termina, a partida é encerrada e você volta ao mapa. O campo é gerado de novo a cada entrada, com asteroides e minérios em lugares aleatórios.")
            .width(cw).wrap().labelAlign(Align.center);
        in.row();
        status.setWrap(true);
        status.setAlignment(Align.center);
        in.add(status).width(cw).padTop(14f);
        in.row();
        timer.setWrap(true);
        timer.setAlignment(Align.center);
        in.add(timer).width(cw).padTop(4f);
        in.row();
        in.table(Styles.black6, t -> {
            t.margin(10f).left();
            t.add("Inventário global").color(Pal.accent).left();
            t.row();
            t.add(globalItems).left().padTop(6f);
        }).width(cw).padTop(14f).left();
        in.row();
        in.table(Styles.black6, t -> {
            t.margin(10f).left();
            t.add("Carga no núcleo de Gier").color(Pal.accent).left();
            t.row();
            t.add(cargoItems).left().padTop(6f);
            t.row();
            t.add("Durante a expedição, recolha a carga pelo botão ao lado do relógio no HUD.").color(Color.lightGray).left().wrap().width(cw - 24f).padTop(6f);
        }).width(cw).padTop(8f).left();
        in.row();
        in.table(Styles.black6, t -> {
            t.margin(10f).left();
            t.add("Artefatos").color(Pal.accent).left();
            t.row();
            t.add(artifactItems).left().padTop(6f);
            t.row();
            artifactStatus.setWrap(true);
            t.add(artifactStatus).color(Color.lightGray).width(cw - 24f).left().padTop(6f);
            t.row();
            t.add("A carga recolhida é empacotada em artefatos (custo por nível T: 15/25/40/65/100/160 de minério); pesquisar um artefato sobe os módulos da categoria dele em tantos níveis.").color(Color.lightGray).left().wrap().width(cw - 24f).padTop(6f);
        }).width(cw).padTop(8f).left();

        ScrollPane pane = new ScrollPane(in);
        pane.setFadeScrollBars(false);
        cont.add(pane).grow();

        buttons.defaults().size(bw, 60f).pad(4f);
        buttons.button("Iniciar expedição", Icon.play, () -> chooseAndLeave(true))
            .disabled(b -> ExpeditionClock.active());
        buttons.button("Entrar na expedição", Icon.play, () -> chooseAndLeave(false))
            .disabled(b -> !ExpeditionClock.active() || ExpeditionClock.inExpedition());
        if(!oneRow) buttons.row();
        buttons.button("Recolher carga", Icon.download, this::collectCargo)
            .disabled(b -> !ExpeditionClock.hasCargo())
            .tooltip("Entre em Gier e mantenha recursos no núcleo para recolher.");
        buttons.button("Finalizar expedição", Icon.cancel, this::finishExpedition)
            .disabled(b -> !ExpeditionClock.active());

        shown(() -> {
            rebuildItems();
            rebuild();
        });
        update(this::rebuild);
    }

    private void rebuild(){
        boolean active = ExpeditionClock.active();

        if(active){
            status.setText("Gier é gerado de novo a cada entrada: asteroides e minérios em lugares aleatórios.");
            timer.setText("Tempo restante: " + ExpeditionClock.formattedRemaining());
        }else{
            status.setText(ExpeditionClock.lastWithdrawn ? "A última expedição terminou por prazo vencido." : "Nenhuma expedição ativa.");
            timer.setText("Inicie uma expedição para abrir Gier.");
        }

        timer.setColor(ExpeditionClock.lowTime() ? Color.scarlet : Color.white);

        var queue = ExpeditionClock.artifactQueue();
        if(queue.isEmpty()){
            artifactStatus.setText("Nenhuma pesquisa de artefato na fila.");
        }else{
            String[] parts = queue.first().split(":");
            String researching = artifactName(parts[0]) + (parts.length > 1 ? " T" + parts[1] : "");
            artifactStatus.setText("Pesquisando: " + researching + " (" + Strings.formatMillis(ExpeditionClock.artifactRemainingMillis()) + ") — fila: " + queue.size + "/4");
        }
    }

    /** Rebuilds both item lists; called when the dialog is shown and after a manual collection. */
    private void rebuildItems(){
        buildItemList(globalItems, GlobalInventory.items());

        Sector sector = ExpeditionClock.sector();
        buildItemList(cargoItems, sector == null ? new ItemSeq() : sector.items());

        rebuildArtifacts();
    }

    /** Rebuilds the artifact rows: held count per type plus its research-enqueue button. */
    private void rebuildArtifacts(){
        artifactItems.clear();
        artifactItems.top().left();

        for(String type : ExpeditionClock.artifactTypes){
            int count = ExpeditionClock.artifactCount(type);
            StringBuilder breakdown = new StringBuilder();
            for(int level = 1; level <= 6; level++){
                int held = ExpeditionClock.artifactCount(type, level);
                if(held > 0) breakdown.append(" T").append(level).append("×").append(held);
            }
            artifactItems.add(artifactName(type) + " ×" + count + (count > 0 ? " (" + breakdown.toString().trim() + ")" : ""))
                .color(artifactColor(type)).left().growX().padRight(8f);
            artifactItems.button("Pesquisar", () -> {
                ExpeditionClock.enqueueArtifact(type);
                rebuildArtifacts();
            }).disabled(b -> count <= 0 || ExpeditionClock.artifactQueue().size >= 4)
                .size(134f, 36f);
            artifactItems.row();
        }
    }

    private static String artifactName(String type){
        return switch(type){
            case "cargueiro" -> "Cargueiro";
            case "mineracao" -> "Mineração";
            case "combate" -> "Combate";
            case "arma" -> "Arma";
            default -> "Escudo";
        };
    }

    private static Color artifactColor(String type){
        return switch(type){
            case "cargueiro" -> Color.valueOf("ffd75e");
            case "mineracao" -> Color.valueOf("c58aff");
            case "combate" -> Color.valueOf("7dff6a");
            case "arma" -> Color.valueOf("ff7d9c");
            default -> Color.valueOf("6ad2ff");
        };
    }

    private void buildItemList(Table table, ItemSeq stacks){
        table.clear();
        table.top().left();

        if(stacks == null || stacks.total <= 0){
            table.add("Nenhum recurso").color(Color.lightGray).left();
            return;
        }

        int i = 0;
        for(ItemStack stack : stacks){
            table.image(stack.item.uiIcon).size(iconSmall).padRight(4f);
            table.add(UI.formatAmount(stack.amount)).minWidth(48f).left();
            table.add(stack.item.localizedName).color(Color.lightGray).left().padRight(14f);

            if(++i % 2 == 0){
                table.row();
            }
        }
    }

    private void collectCargo(){
        ItemSeq collected = ExpeditionClock.collectCargo();

        if(collected.total <= 0){
            ui.showInfoToast("Nenhuma carga no núcleo de Gier.", 4f);
        }else{
            ui.showInfoToast("Carga recolhida: " + GlobalInventory.format(collected), 6f);
        }

        rebuildItems();
        rebuild();
    }

    private void finishExpedition(){
        Sector sector = ExpeditionClock.sector();
        boolean cargoWaiting = sector != null && sector.items().total > 0;

        if(!ExpeditionClock.inExpedition() && cargoWaiting){
            ui.showConfirm("Finalizar expedição",
                "A carga ainda está no núcleo de Gier e será perdida: o campo é sorteado de novo a cada entrada. Entre na expedição e use \"Recolher carga\" antes de finalizar.\n\nFinalizar mesmo assim?",
                ExpeditionClock::finish);
        }else{
            ExpeditionClock.finish();
        }
    }

    /** Shows the aerial unit picker before starting/entering the expedition. */
    private void chooseAndLeave(boolean startFirst){
        Sector sector = ExpeditionClock.sector();
        if(sector == null) return;
        if(headless || ui == null || net.client()){
            ExpeditionRoster.prepareEntry(new Seq<>());
            finishLeaving(startFirst);
            return;
        }
        new ExpeditionUnitsDialog(selected -> {
            ExpeditionRoster.prepareEntry(selected);
            finishLeaving(startFirst);
        }).show();
    }

    private void finishLeaving(boolean startFirst){
        if(startFirst && !ExpeditionClock.active()) ExpeditionClock.start();
        leave();
    }

    /** Leaves to the expedition sector without showing the whole planet map first. */
    private void leave(){
        hide();

        Sector sector = ExpeditionClock.sector();
        if(sector == null) return;

        PlanetDialog dialog = ui.planet;
        dialog.mode = PlanetDialog.Mode.look;
        dialog.launchSector = null;
        dialog.selectSector(sector);
        dialog.playSelected(true);
    }
}
