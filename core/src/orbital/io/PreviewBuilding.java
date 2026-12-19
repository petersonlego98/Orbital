package orbital.io;

import arc.util.Pack;
import orbital.game.Team;
import orbital.world.Tile;
import java.io.*;

public final class PreviewBuilding{
    private PreviewBuilding(){}

    // Only the common prefix is needed. Subclass payloads depend on the original content.
    public static void read(DataInput in, Tile tile, int length) throws IOException{
        if(length < 7) throw new IOException("Invalid preview building length: " + length);
        in.readByte(); // revision
        in.readFloat(); // health
        in.readByte(); // rotation
        Team team = Team.get(in.readByte());
        if(tile.build != null) tile.build.team = team;
        skip(in, length - 7);
    }

    public static void readLegacy(DataInput in, Tile tile) throws IOException{
        int length = in.readUnsignedShort();
        if(length < 4) throw new IOException("Invalid legacy building length: " + length);
        in.readByte();
        in.readUnsignedShort();
        int team = Pack.leftByte(in.readByte());
        if(team == 8){
            if(length < 5) throw new IOException("Missing legacy team");
            team = in.readUnsignedByte();
            length--;
        }
        if(tile.build != null) tile.build.team = Team.get(team);
        skip(in, length - 4);
    }

    private static void skip(DataInput in, int left) throws IOException{
        while(left > 0){
            int skipped = in.skipBytes(left);
            if(skipped <= 0) throw new EOFException();
            left -= skipped;
        }
    }
}
