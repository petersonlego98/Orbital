package orbital.game.metrics;

import arc.files.Fi;
import java.util.Properties;
import java.io.*;

/** A bounded, human-readable report separate from campaign data. */
public final class FunnelStore{
    private final Fi file;

    public FunnelStore(Fi file){
        this.file = file;
    }

    Properties read() throws IOException{
        Properties data = new Properties();
        if(file.exists()){
            try(InputStream in = file.read()){
                data.load(in);
            }
        }
        return data;
    }

    void write(Properties data) throws IOException{
        Fi temp = file.sibling(file.name() + ".tmp");
        try(OutputStream out = temp.write(false)){
            data.store(out, "Orbital local funnel / UTC epoch days / milestone values in epoch ms");
        }
        if(File.separatorChar == '\\'){
            java.nio.file.Files.move(temp.file().toPath(), file.file().toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }else if(!temp.file().renameTo(file.file())){
            throw new IOException("Cannot replace local funnel report");
        }
    }
}
