package orbital.ui.dialogs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.scene.style.*;
import arc.scene.ui.*;
import arc.scene.ui.Button;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import orbital.game.multiplayer.*;
import orbital.game.space.MpMatch;
import orbital.gen.*;
import orbital.graphics.*;
import orbital.ui.*;

import static orbital.Vars.*;

/** Host waiting room and client lobby for the P2P battlefield. Dynamic roster, no player limit. */
public class MultiplayerLobbyDialog extends BaseDialog{
    private final String joinCode;
    private MpHost host;
    private MpClient client;
    private boolean started;
    private boolean hostMode;

    private Label codeLabel, linkLabel, statusLabel, countLabel, progressLabel, errorLabel;
    private Image qrImage, ownSwatch;
    private Texture qrTexture;
    private Table rosterTable;
    private Button retryButton, startButton;
    private String rosterSignature = "";
    private float refreshTimer;
    private String expectedCode;

    /** @param joinCode null creates a room; otherwise joins that code. */
    public MultiplayerLobbyDialog(String joinCode){
        super(Core.bundle.get("portal.mp.title", "Batalha Multiplayer"));
        this.joinCode = joinCode;
        hostMode = joinCode == null;
        if(hostMode){
            host = new MpHost();
            expectedCode = host.roomCode;
        }else{
            expectedCode = ShortCode.normalize(joinCode);
            startClient(expectedCode);
        }
        buildContent();
        hidden(() -> {
            disposeQr();
            if(!started){
                if(client != null) client.cancel();
            }
            if(host != null) host.close();
            if(client != null && started) client.close();
        });
    }

    public static void openJoin(String code){
        if(Core.app == null || ui == null) return;
        String normalized = ShortCode.normalize(code);
        if(normalized.isEmpty()){
            ui.showInfoToast(Core.bundle.get("portal.mp.invalid_code", "Código inválido"), 2f);
            return;
        }
        MultiplayerLobbyDialog dialog = new MultiplayerLobbyDialog(normalized);
        dialog.show(Core.scene);
    }

    private void startClient(String code){
        if(client != null) client.close();
        client = new MpClient(code);
        client.startDiscovery();
    }

    private void buildContent(){
        cont.clearChildren();
        buttons.clearChildren();
        rosterTable = new Table();
        rosterTable.top().left();
        rosterSignature = "";
        if(hostMode) buildHost(); else buildClient();
        addCloseListener();
    }

    private void buildHost(){
        cont.margin(12f);
        cont.top();
        cont.add(Core.bundle.get("portal.mp.code", "Código da sala")).style(Styles.outlineLabel).row();
        codeLabel = cont.add(host.roomCode).style(Styles.outlineLabel).fontScale(2f).color(Pal.accent).padBottom(6f).get();
        cont.row();
        cont.table(copyRow -> {
            copyRow.defaults().height(52f).pad(4f);
            copyRow.button(b -> b.add(Core.bundle.get("portal.mp.copy_code", "Copiar Código")), Styles.flatt, () -> copy(host.roomCode)).width(190f);
            copyRow.button(b -> b.add(Core.bundle.get("portal.mp.copy_link", "Copiar Link")), Styles.flatt, () -> copy(host.link())).width(180f);
            copyRow.button(b -> b.add(Core.bundle.get("portal.mp.share", "Compartilhar")), Styles.flatt, () -> share(host.link())).width(170f);
        }).row();
        cont.table(qrRow -> {
            String link = host.link();
            Texture tex = makeQr(link);
            Drawable qrDrawable = tex == null ? Tex.whiteui : new TextureRegionDrawable(new TextureRegion(tex));
            qrImage = qrRow.image(qrDrawable).size(170f).pad(8f).get();
            qrRow.table(info -> {
                info.left().top();
                info.add(Core.bundle.get("portal.mp.link", "Link da sala")).style(Styles.outlineLabel).left().row();
                linkLabel = info.add(link).style(Styles.outlineLabel).color(Color.lightGray).wrap().width(360f).left().pad(4f).get();
                info.row();
                statusLabel = info.add(host.networkStatus()).style(Styles.outlineLabel).color(Color.white).left().wrap().width(360f).pad(4f).get();
                info.row();
                countLabel = info.add("").style(Styles.outlineLabel).left().pad(4f).get();
            }).left().growX();
        }).width(560f).row();
        ScrollPane pane = new ScrollPane(rosterTable);
        pane.setScrollingDisabled(true, false);
        cont.add(pane).growX().height(260f).padTop(8f).row();
        errorLabel = cont.add("").style(Styles.outlineLabel).color(Pal.remove).padTop(4f).get();
        buttons.margin(8f);
        startButton = buttons.button(b -> b.add(Core.bundle.get("portal.mp.start", "Iniciar Batalha")), Styles.flatt, this::startHostBattle).size(230f, 64f).pad(4f).get();
        buttons.button(b -> b.add(Core.bundle.get("portal.mp.close", "Fechar Sala / Voltar")), Styles.flatt, this::hide).size(250f, 64f).pad(4f);
    }

    private void buildClient(){
        cont.margin(12f);
        cont.top();
        cont.add(Core.bundle.get("portal.mp.title", "Batalha Multiplayer")).style(Styles.outlineLabel).row();
        progressLabel = cont.add("").style(Styles.outlineLabel).fontScale(1.35f).color(Pal.accent).pad(8f).wrap().width(560f).get();
        cont.row();
        cont.table(colorRow -> {
            colorRow.add(Core.bundle.get("portal.mp.own_color", "Sua cor da Oct")).style(Styles.outlineLabel).padRight(6f);
            ownSwatch = colorRow.image(Tex.whiteui).size(26f).get();
            ownSwatch.setColor(Color.gray);
        }).visible(() -> client != null && client.ownColor() != 0).row();
        ScrollPane pane = new ScrollPane(rosterTable);
        pane.setScrollingDisabled(true, false);
        cont.add(pane).growX().height(300f).padTop(10f).row();
        errorLabel = cont.add("").style(Styles.outlineLabel).color(Pal.remove).padTop(6f).wrap().width(560f).get();
        buttons.margin(8f);
        retryButton = buttons.button(b -> b.add(Core.bundle.get("portal.mp.retry", "Tentar Novamente")), Styles.flatt, this::retryClient).size(230f, 64f).pad(4f).get();
        retryButton.visible(() -> client != null && client.state() == MpClient.State.FAILED);
        buttons.button(b -> b.add(Core.bundle.get("portal.mp.back", "Voltar")), Styles.flatt, this::hide).size(200f, 64f).pad(4f);
    }

    private void retryClient(){
        if(joinCode == null || !ShortCode.isValid(joinCode)) return;
        startClient(ShortCode.normalize(joinCode));
        progressLabel.setText(client.progress());
        errorLabel.setText("");
        rosterSignature = "";
    }

    private void copy(String text){
        Core.app.setClipboardText(text);
        ui.showInfoFade(Core.bundle.get("copied", "Copiado!"));
    }

    private void share(String text){
        if(platform != null && platform.canShareText()){
            platform.shareText(text);
        }else{
            copy(text);
        }
    }

    private Texture makeQr(String link){
        try{
            QrCode qr = QrCode.encode(link);
            int scale = 5;
            Pixmap pixmap = new Pixmap((qr.size + 8) * scale, (qr.size + 8) * scale);
            pixmap.fill(Color.white);
            int black = Color.black.rgba8888();
            for(int y = 0; y < qr.size; y++){
                for(int x = 0; x < qr.size; x++){
                    if(qr.modules[y][x]) pixmap.fillRect((x + 4) * scale, (y + 4) * scale, scale, scale, black);
                }
            }
            Texture tex = new Texture(pixmap);
            tex.setFilter(Texture.TextureFilter.nearest, Texture.TextureFilter.nearest);
            pixmap.dispose();
            qrTexture = tex;
            return tex;
        }catch(Throwable ignored){
            return null;
        }
    }

    private void disposeQr(){
        if(qrTexture != null){
            try{ qrTexture.dispose(); }catch(Throwable ignored){}
            qrTexture = null;
        }
    }

    private void startHostBattle(){
        if(host == null) return;
        host.poll();
        MpMatch match = host.startMatch();
        if(match == null){
            ui.showInfoToast(Core.bundle.get("portal.mp.host.closed", "Sala fechada ou indisponível"), 2f);
            return;
        }
        started = true;
        hide();
        openMatch(match);
    }

    private void openMatch(MpMatch match){
        if(ui == null || ui.planet == null){
            match.close();
            return;
        }
        if(ui.planet.isShown()) ui.planet.hide();
        ui.planet.battle().enterMultiplayer(match, () -> {
            if(ui != null && ui.planet != null) ui.planet.show();
        });
    }

    @Override
    public void act(float delta){
        super.act(delta);
        if(started) return;
        if(hostMode && host != null){
            host.poll();
            if(statusLabel != null) statusLabel.setText(host.networkStatus());
            if(startButton != null) startButton.setDisabled(host.state() != MpHost.State.OPEN);
            if(errorLabel != null && !host.error().isEmpty()) errorLabel.setText(host.error());
            refreshRoster(host.players());
            if(host.playerCount() > 0 && countLabel != null){
                countLabel.setText(Core.bundle.get("portal.mp.players", "Jogadores conectados: {0}").replace("{0}", Integer.toString(host.playerCount())));
            }
        }else if(client != null){
            client.poll();
            if(progressLabel != null){
                String text = client.state() == MpClient.State.LOBBY ? Core.bundle.get("portal.mp.waiting_host", "Aguardando o host iniciar") : client.progress();
                progressLabel.setText(text);
                progressLabel.setColor(client.state() == MpClient.State.FAILED ? Pal.remove : Pal.accent);
            }
            if(errorLabel != null) errorLabel.setText(client.state() == MpClient.State.FAILED ? client.errorText() : "");
            if(ownSwatch != null && client.ownColor() != 0){
                ownSwatch.setColor(PlayerColors.red(client.ownColor()), PlayerColors.green(client.ownColor()), PlayerColors.blue(client.ownColor()), 1f);
            }
            refreshRoster(client.players());
            if(client.state() == MpClient.State.STARTED){
                MpMatch match = client.takeMatch();
                if(match != null){
                    started = true;
                    hide();
                    openMatch(match);
                }
            }
        }
    }

    private void refreshRoster(java.util.List<MpPackets.PlayerInfo> players){
        StringBuilder signature = new StringBuilder();
        for(MpPackets.PlayerInfo p : players){
            signature.append(p.id).append('|').append(p.name).append('|').append(p.color).append('|').append(p.host).append('|').append(p.route).append('|').append(p.latencyMs).append(';');
        }
        if(signature.toString().equals(rosterSignature)) return;
        rosterSignature = signature.toString();
        rosterTable.clearChildren();
        for(MpPackets.PlayerInfo p : players){
            Table row = new Table(Styles.black6);
            row.margin(5f);
            Image swatch = row.image(Tex.whiteui).size(24f).padRight(8f).get();
            swatch.setColor(PlayerColors.red(p.color), PlayerColors.green(p.color), PlayerColors.blue(p.color), 1f);
            row.add(p.name).style(Styles.outlineLabel).growX().left();
            if(p.host) row.add(Core.bundle.get("portal.mp.host", "Host")).style(Styles.outlineLabel).color(Pal.accent).padLeft(8f);
            row.add(p.route == null ? "LAN" : p.route).style(Styles.outlineLabel).color(Color.lightGray).padLeft(10f);
            String latency = p.id == (hostMode ? (host == null ? 0 : host.hostId) : (client == null ? 0 : client.clientId)) ? "" : (p.latencyMs >= 0 ? p.latencyMs + " ms" : "");
            row.add(latency).style(Styles.outlineLabel).color(Color.lightGray).padLeft(8f).width(70f).right();
            rosterTable.add(row).growX().pad(3f).row();
        }
    }
}
