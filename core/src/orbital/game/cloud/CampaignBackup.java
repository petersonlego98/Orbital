package orbital.game.cloud;

import arc.files.Fi;
import java.io.*;
import java.util.Arrays;
import static orbital.Vars.dataDirectory;

public final class CampaignBackup{
    private CampaignBackup(){}

    /** Content-addressed copies keep both sides of a conflict without duplicating retries. */
    public static void keep(CampaignPacket packet) throws IOException{
        if(packet == null) return;
        if(!packet.key.matches("[a-zA-Z0-9_-]+")) throw new IOException("Invalid campaign key");
        Fi folder = dataDirectory.child("campaign-backups").child(packet.key).child(packet.hash);
        Fi copy = folder.child("snapshot.bin");
        if(!copy.exists() || !Arrays.equals(copy.readBytes(), packet.encode())) replace(copy, packet.encode());
        if(packet.key.startsWith(CampaignStore.prefix)){
            Fi map = folder.child("sector.msav");
            if(!map.exists() || !Arrays.equals(map.readBytes(), packet.data)) replace(map, packet.data);
        }
    }

    /** A sibling rename on Android replaces the target atomically. Never delete a target on failure. */
    public static void replace(Fi target, byte[] bytes) throws IOException{
        Fi temp = target.sibling(target.name() + ".backup-staging");
        target.parent().mkdirs();
        try{
            try(FileOutputStream out = new FileOutputStream(temp.file())){
                out.write(bytes);
                out.getFD().sync();
            }
            if(!Arrays.equals(bytes, temp.readBytes())) throw new IOException("Incomplete campaign staging file");
            if(File.separatorChar == '\\'){
                // File.renameTo on Windows refuses to replace a previously restored save.
                java.nio.file.Files.move(temp.file().toPath(), target.file().toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }else if(!temp.file().renameTo(target.file())){
                throw new IOException("Unable to install campaign file");
            }
        }finally{
            if(temp.exists()) temp.delete();
        }
    }
}
