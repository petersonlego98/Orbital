package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.content.*;
import orbital.core.*;
import orbital.game.*;
import orbital.gen.*;
import orbital.type.*;
import orbital.ui.*;
import orbital.world.blocks.campaign.LaunchPad;
import orbital.world.blocks.campaign.LaunchPad.LaunchPadBuild;
import orbital.world.modules.*;

import static orbital.Vars.*;

/** Lets the player choose the resource(s) and amount(s) a launch pad takes from the sector core. */
public class LaunchCargoDialog extends BaseDialog{
    private final LaunchPadBuild pad;
    private final @Nullable ItemModule core;
    private final boolean singleItem;
    private final int capacity;
    private final ItemSeq selected = new ItemSeq();
    private final Table list = new Table();
    private Label total;

    private final arc.func.Cons<orbital.type.ItemSeq> onConfirm;

    public LaunchCargoDialog(LaunchPadBuild pad){
        this(pad, null);
    }

    public LaunchCargoDialog(LaunchPadBuild pad, arc.func.Cons<orbital.type.ItemSeq> onConfirm){
        super(Core.bundle.get("launch.cargo.title"));
        this.onConfirm = onConfirm;
        this.pad = pad;
        this.core = state.rules.defaultTeam.core() == null ? null : state.rules.defaultTeam.core().items;
        this.singleItem = !(pad.block instanceof LaunchPad launch && launch.acceptMultipleItems);
        this.capacity = Math.max(0, pad.cargoRoom());

        //start from the cargo already loaded in the pad
        pad.cargo.each((item, amount) -> {
            if(selected.total < capacity) selected.add(item, Math.min(amount, capacity - selected.total));
        });

        float width = Math.min(540f, Math.max(260f, Core.graphics.getWidth() / Scl.scl(1f) - 80f));
        cont.margin(12f);
        cont.add("@launch.cargo.help").width(width).wrap().left().row();
        total = new Label("", Styles.outlineLabel);
        cont.add(total).left().padTop(6f).row();
        ScrollPane pane = new ScrollPane(list, Styles.smallPane);
        pane.setFadeScrollBars(false);
        pane.setScrollingDisabled(true, false);
        float height = Math.max(180f, Core.graphics.getHeight() / Scl.scl(1f) - 300f);
        cont.add(pane).width(width).maxHeight(height).padTop(8f).row();
        cont.add("@launch.cargo.hint").color(Color.lightGray).width(width).wrap().left().padTop(6f).row();

        rebuild();
        addCloseButton();
        buttons.button("@launch.cargo.confirm", Icon.ok, this::confirm)
            .disabled(b -> selected.total <= 0 && pad.cargo.total <= 0)
            .size(210f, 64f);
    }

    /** @return what the player can still choose of this item: the core stock plus what is already loaded. */
    private int stock(Item item){
        return (core == null ? 0 : core.get(item)) + pad.cargo.get(item);
    }

    private void rebuild(){
        list.clearChildren();
        list.top().left();

        if(core == null || core.total() == 0 && pad.cargo.total <= 0){
            list.add("@launch.cargo.empty").color(Color.lightGray).left().pad(8f);
            updateTotal();
            return;
        }

        int columns = Core.graphics.isPortrait() || Core.graphics.getWidth() < Scl.scl(760f) ? 1 : 2;
        int col = 0;
        for(Item item : content.items()){
            int available = stock(item);
            if(available <= 0) continue;

            list.table(Styles.black6, row -> {
                row.margin(4f).left();
                row.image(item.uiIcon).size(iconSmall).padRight(6f);
                row.add(item.localizedName).left().width(118f).ellipsis(true);
                row.add(UI.formatAmount(available)).color(Color.lightGray).left().width(58f).padRight(2f);
                row.button("-", Styles.flatt, () -> change(item, -step(selected.get(item)))).size(38f, 38f);
                row.label(() -> selected.get(item) + "").width(52f).left().padLeft(4f).padRight(4f);
                row.button("+", Styles.flatt, () -> change(item, step(selected.get(item)))).size(38f, 38f);
                row.button(Icon.pencil, Styles.flati, () -> edit(item)).size(38f, 38f);
            }).pad(2f).left();

            if(++col % columns == 0) list.row();
        }
        if(col % columns != 0) list.row();

        updateTotal();
    }

    private void change(Item item, int delta){
        int current = selected.get(item);
        int room = capacity - (selected.total - current);
        int max = Math.max(0, Math.min(stock(item), room));
        setSelected(item, Math.max(0, Math.min(max, current + delta)));
    }

    private void setSelected(Item item, int amount){
        if(singleItem && amount > 0){
            selected.clear();
            selected.add(item, amount);
        }else{
            selected.set(item, amount);
        }
        updateTotal();
    }

    private void edit(Item item){
        int current = selected.get(item);
        int room = capacity - (selected.total - current);
        int max = Math.max(0, Math.min(stock(item), room));
        ui.showTextInput("@configure", item.localizedName, 10, current + "", true, str -> {
            int amount = Strings.parseInt(str, -1);
            if(amount < 0 || amount > max){
                ui.showInfo(Core.bundle.format("configure.invalid", max));
                return;
            }
            setSelected(item, amount);
        });
    }

    private void updateTotal(){
        if(total != null) total.setText(Core.bundle.format("launch.cargo.total", selected.total, capacity));
    }

    private int step(int amount){
        if(amount < 10) return 1;
        if(amount < 100) return 10;
        return 100;
    }

    private void confirm(){
        if(pad == null || !pad.isValid()){
            hide();
            return;
        }
        ItemSeq loaded = pad.applyCargo(selected);
        if(loaded.total <= 0 && selected.total > 0){
            ui.showInfo("@launch.cargo.failed");
            return;
        }
        if(loaded.total > 0){
            ui.showInfoToast(Core.bundle.format("launch.cargo.loaded", GlobalInventory.format(loaded)), 5f);
        }
        hide();
        if(onConfirm != null) onConfirm.get(loaded);
    }
}
