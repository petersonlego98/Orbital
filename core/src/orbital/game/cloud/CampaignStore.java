package orbital.game.cloud;

import arc.Core;
import arc.files.Fi;
import orbital.game.*;
import orbital.io.*;
import orbital.type.*;
import java.io.*;
import java.util.*;
import java.util.zip.InflaterInputStream;

import static orbital.Vars.*;
import static orbital.game.cloud.CampaignProfile.*;

/** All live game state and Arc serialization are accessed on the game thread. */
public final class CampaignStore{
    public static final String prefix = "orbital-sector-v1-";
    private static final String marker = "pgs-campaign-base-";
    public final String key;
    public final Sector sector;
    private final Saves saves;

    public CampaignStore(String key, Sector sector){
        this(key, sector, sector == null ? null : control.saves);
    }

    public CampaignStore(String key, Sector sector, Saves saves){
        this.key = key;
        this.sector = sector;
        this.saves = saves;
    }

    public static String key(Sector sector){
        return prefix + sector.planet.name + "-" + sector.id;
    }

    public static boolean eligible(Sector sector){
        return sector != null && sector.squadSeed < 0 && !ExpeditionClock.isExpedition(sector)
            && sector.planet.name.matches("[a-zA-Z0-9_-]+") && key(sector).length() <= 100;
    }

    /** Remote names are only matched against known sectors, never interpreted as paths. */
    public static List<CampaignStore> slots(Set<String> remote, Sector only){
        List<CampaignStore> slots = new ArrayList<>();
        slots.add(new CampaignStore(unlocks, null));
        slots.add(new CampaignStore(inventory, null));
        for(Planet planet : content.planets()){
            for(Sector sector : planet.sectors){
                if((only != null && sector != only) || !eligible(sector)) continue;
                String name = key(sector);
                if(remote.contains(name) || sector.save != null || control.saves.getSectorFile(sector).exists()){
                    slots.add(new CampaignStore(name, sector));
                }
            }
        }
        return slots;
    }

    public String base(){
        return Core.settings.getString(marker + key, "");
    }

    public void synced(String hash){
        Core.settings.put(marker + key, hash);
        Core.settings.remove("pgs-deleted-" + key);
    }

    public boolean deleted(){
        return sector != null && (Core.settings.getBool("pgs-deleted-" + key, false)
            || SaveIO.backupFileFor(saves.getSectorFile(sector)).exists());
    }

    public CampaignPacket capture() throws IOException{
        if(sector == null){
            CampaignPacket packet = CampaignProfile.capture(key);
            return packet.data.length == 0 && base().isEmpty() ? null : packet;
        }
        Fi file = saves.getSectorFile(sector);
        if(!file.exists()) return null;
        if(file.length() > CampaignPacket.limit) throw new IOException("Oversized sector save");
        byte[] info = Core.settings.getBytes(infoKey(), null);
        if(info == null){
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            JsonIO.writeBytes(sector.info, null, new DataOutputStream(bytes));
            info = bytes.toByteArray();
        }
        return new CampaignPacket(key, file.readBytes(), info, file.lastModified());
    }

    private String infoKey(){
        return sector.planet.name + "-s-" + sector.id + "-info";
    }

    private SectorInfo decodeInfo(CampaignPacket packet) throws IOException{
        SectorInfo info = JsonIO.readBytes(SectorInfo.class, null,
            new DataInputStream(new ByteArrayInputStream(packet.info)));
        if(info == null || info.items == null || info.resources == null) throw new IOException("Invalid sector information");
        if(info.freightFuel < 0 || info.freightFuel > FreightFuel.capacity || info.freightRefill < 0){
            throw new IOException("Invalid freight fuel");
        }
        if(info.contracts != null && !info.contracts.valid()) throw new IOException("Invalid sector contracts");
        FreightTrip trip = info.freight;
        if(trip != null){
            if(trip.item == null || trip.item.isEmpty() || trip.planet == null || trip.planet.isEmpty()
                || trip.sector < 0 || trip.amount < 1 || trip.amount > 1000
                || (sector.planet.name.equals(trip.planet) && sector.id == trip.sector)){
                throw new IOException("Invalid pending freight");
            }
            if(trip.id != null) validateReceipt(trip.id);
        }
        if(info.freightReceipts != null){
            for(String id : info.freightReceipts) validateReceipt(id);
        }
        return info;
    }

    private static void validateReceipt(String id) throws IOException{
        try{
            if(id == null || id.length() != 36 || !UUID.fromString(id).toString().equals(id)){
                throw new IOException("Invalid freight identity");
            }
        }catch(IllegalArgumentException invalid){
            throw new IOException("Invalid freight identity", invalid);
        }
    }

    public SaveMeta validate(CampaignPacket packet) throws IOException{
        if(!key.equals(packet.key)) throw new IOException("Wrong snapshot name");
        if(sector == null){
            CampaignProfile.read(packet);
            return null;
        }
        decodeInfo(packet);
        //getMeta alone only reads the beginning. Also verify the complete zlib stream.
        try(InputStream in = new InflaterInputStream(new ByteArrayInputStream(packet.data))){
            byte[] buffer = new byte[16384];
            long size = 0;
            for(int n; (n = in.read(buffer)) != -1; ){
                if((size += n) > 256L * 1024 * 1024) throw new IOException("Inflated sector too large");
            }
        }
        try(DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(packet.data)))){
            SaveMeta meta = SaveIO.getMeta(in);
            if(meta.rules == null || meta.rules.sector != sector || !eligible(sector)) throw new IOException("Sector mismatch");
            return meta;
        }
    }

    public void restore(CampaignPacket packet) throws IOException{
        if(!state.isMenu() || net.active()) throw new IOException("Cannot restore during a game");
        SaveMeta meta = validate(packet);
        if(sector == null){
            CampaignProfile.restore(packet);
            return;
        }
        SectorInfo info = decodeInfo(packet);
        Fi file = saves.getSectorFile(sector);
        CampaignBackup.replace(file, packet.data);
        Core.settings.put(infoKey(), packet.info);
        sector.info = info;
        saves.attachRestoredSector(sector, meta);
        arc.Events.fire(orbital.game.EventType.FunnelEvent.restored);
    }
}
