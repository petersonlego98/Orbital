package orbital.graphics;

import arc.files.Fi;
import arc.graphics.*;
import arc.graphics.gl.FileTextureData;
import java.nio.ByteBuffer;

/** Limit the size of each transfer without copying or changing the source pixmap. */
public final class AtlasStorage extends FileTextureData{
    private static final int bytesPerBatch = 1024 * 1024;

    interface Rows{
        void send(int y, int height, ByteBuffer data);
    }

    AtlasStorage(Fi file, Pixmap pixels, boolean mipmaps){
        super(file, pixels, mipmaps);
    }

    static void batches(Pixmap image, Rows rows){
        int stride = image.width * 4;
        int step = Math.max(1, bytesPerBatch / stride);
        ByteBuffer data = image.pixels.duplicate();
        data.clear();
        for(int y = 0; y < image.height; y += step){
            int count = Math.min(step, image.height - y);
            data.limit((y + count) * stride);
            data.position(y * stride);
            rows.send(y, count, data.slice());
        }
    }

    @Override public boolean isCustom(){
        return true;
    }

    @Override public void consumeCustomData(int target){
        Pixmap image = consumePixmap();
        try{
            Gl.texImage2D(target, 0, image.getGLInternalFormat(), image.width, image.height, 0,
                image.getGLFormat(), image.getGLType(), null);
            batches(image, (y, height, data) -> Gl.texSubImage2D(target, 0, 0, y, image.width, height,
                image.getGLFormat(), image.getGLType(), data));
            if(useMipMaps()) Gl.generateMipmap(target);
        }finally{
            if(disposePixmap()) image.dispose();
        }
    }
}
