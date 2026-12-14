package orbital.game.cloud;

import orbital.ctype.*;
import orbital.game.GlobalInventory;
import orbital.type.*;
import java.io.*;
import java.util.*;
import static orbital.Vars.*;

/** Names, never numeric content IDs. Inventory amounts are replaced, never added across devices. */
public final class CampaignProfile{
    public static final String inventory = "orbital-inventory-v1", unlocks = "orbital-unlocks-v1";
    private static final ContentType[] types = {ContentType.block, ContentType.item, ContentType.liquid,
        ContentType.unit, ContentType.sector, ContentType.planet};

    private CampaignProfile(){}

    public static CampaignPacket capture(String key) throws IOException{
        TreeMap<String, Integer> values = new TreeMap<>();
        if(key.equals(inventory)){
            for(ItemStack stack : GlobalInventory.items()) values.put(stack.item.name, stack.amount);
        }else{
            for(ContentType type : types){
                for(Content entry : content.getBy(type)){
                    if(entry instanceof UnlockableContent u && !u.alwaysUnlocked && u.unlocked()){
                        values.put(type.name() + "/" + u.name, 1);
                    }
                }
            }
        }
        return packet(key, values);
    }

    private static CampaignPacket packet(String key, Map<String, Integer> values) throws IOException{
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try(DataOutputStream out = new DataOutputStream(bytes)){
            for(var entry : values.entrySet()){
                out.writeUTF(entry.getKey());
                out.writeInt(entry.getValue());
            }
        }
        return new CampaignPacket(key, bytes.toByteArray(), new byte[0], System.currentTimeMillis());
    }

    private static UnlockableContent lookup(String name) throws IOException{
        for(ContentType type : types){
            if(name.startsWith(type.name() + "/")){
                UnlockableContent value = content.getByName(type, name.substring(type.name().length() + 1));
                if(value != null) return value;
            }
        }
        throw new IOException("Unknown unlocked content");
    }

    public static TreeMap<String, Integer> read(CampaignPacket packet) throws IOException{
        TreeMap<String, Integer> values = new TreeMap<>();
        long total = 0;
        try(DataInputStream in = new DataInputStream(new ByteArrayInputStream(packet.data))){
            while(in.available() > 0){
                String name = in.readUTF();
                int count = in.readInt();
                if(count <= 0 || values.put(name, count) != null || (total += count) > Integer.MAX_VALUE){
                    throw new IOException("Invalid campaign amount");
                }
                if(packet.key.equals(inventory)){
                    if(content.item(name) == null) throw new IOException("Unknown inventory item");
                }else{
                    if(!packet.key.equals(unlocks) || count != 1) throw new IOException("Invalid unlock");
                    lookup(name);
                }
            }
        }
        return values;
    }

    public static CampaignPacket union(CampaignPacket a, CampaignPacket b) throws IOException{
        if(!a.key.equals(unlocks) || !b.key.equals(unlocks)) throw new IOException("Only unlocks can be combined");
        var values = read(a);
        values.putAll(read(b));
        return packet(unlocks, values);
    }

    public static void restore(CampaignPacket packet) throws IOException{
        var values = read(packet);
        if(packet.key.equals(inventory)){
            ItemSeq items = GlobalInventory.items();
            items.clear();
            for(var e : values.entrySet()) items.add(content.item(e.getKey()), e.getValue());
            GlobalInventory.save();
        }else{
            for(String name : values.keySet()) lookup(name).quietUnlock();
        }
    }
}
