package orbital.maps;

import arc.Core;
import arc.files.Fi;
import arc.graphics.Pixmap;
import arc.graphics.Texture;
import arc.util.Log;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;

/** Only for the original built-in maps. A changed map falls back to normal generation. */
public final class BundledPreview{
    private BundledPreview(){}

    static boolean install(Map map){
        try{
            Pixmap pixels = read(map);
            if(pixels == null) return false;
            try{
                map.texture = new Texture(pixels);
                return true;
            }finally{
                pixels.dispose();
            }
        }catch(RuntimeException failure){
            Log.warn("Bundled preview unavailable for @: @", map.file, failure);
            return false;
        }
    }

    public static Pixmap read(Map map){
        if(map.custom || map.workshop || map.mod != null || !map.file.path().startsWith("maps/default/")) return null;
        CRC32 crc = new CRC32();
        crc.update(map.file.readBytes());
        String key = "map-previews/" + map.file.nameWithoutExtension() + "-" +
            String.format(java.util.Locale.ROOT, "%08x", crc.getValue());
        Fi image = Core.files.internal(key + ".png"), metadata = Core.files.internal(key + ".dat");
        if(!image.exists() || !metadata.exists()) return null;
        ByteBuffer data = ByteBuffer.wrap(metadata.readBytes());
        if(data.remaining() < 6 || data.get() != 0) return null;
        int spawns = data.getInt(), count = data.get() & 255;
        if(spawns < 0 || count != data.remaining()) return null;
        Pixmap pixels = new Pixmap(image);
        if(pixels.width != map.width || pixels.height != map.height){
            pixels.dispose();
            return null;
        }
        map.spawns = spawns;
        map.teams.clear();
        while(data.hasRemaining()) map.teams.add(data.get() & 255);
        return pixels;
    }
}
