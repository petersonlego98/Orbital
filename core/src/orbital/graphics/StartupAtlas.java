package orbital.graphics;

import arc.assets.*;
import arc.assets.loaders.*;
import arc.files.Fi;
import arc.graphics.*;
import arc.graphics.g2d.TextureAtlas;
import arc.graphics.gl.FileTextureData;
import arc.struct.Seq;
import orbital.Vars;
import orbital.diagnostics.StartupTiming;

/** Android's full atlas only. Keep Arc's page files, filters, wraps and mipmap handling. */
public final class StartupAtlas extends TextureAtlasLoader{
    static final String first = "sprites/sprites.png", last = "sprites/sprites4.png";
    private final AtlasPageQueue queue = new AtlasPageQueue();
    private final AssetManager manager;
    private final boolean parallel;
    private boolean complete;
    private long began, async, upload;
    private int hits, pages;

    public enum Upload{
        arc, firstPage, largePages, allPages;

        boolean usesRows(String path){
            return switch(this){
                case arc -> false;
                case firstPage -> first.equals(path);
                case largePages -> first.equals(path) || last.equals(path);
                case allPages -> true;
            };
        }
    }

    private final Upload uploadMode;

    public StartupAtlas(AssetManager manager, boolean parallel, Upload uploadMode){
        super(manager.getFileHandleResolver());
        this.uploadMode = uploadMode;
        this.manager = manager;
        this.parallel = parallel;
        if(parallel) submit(first);
    }

    private void submit(String path){
        Fi file = manager.getFileHandleResolver().resolve(path);
        queue.submit(path, Vars.mainExecutor, () -> new Pixmap(file));
    }

    public static boolean eligible(long totalMiB, long availableMiB, int cores, boolean lowMemory){
        return !lowMemory && totalMiB >= 3500 && availableMiB >= 768 && cores >= 4;
    }

    @Override public Seq<AssetDescriptor> getDependencies(String name, Fi file, TextureAtlasParameter params){
        began = System.nanoTime();
        var dependencies = super.getDependencies(name, file, params);
        if(complete) return dependencies;
        if(parallel) order(dependencies);
        var loader = new Pages(manager.getFileHandleResolver());
        for(var page : dependencies) manager.setLoader(Texture.class, page.fileName, loader);
        return dependencies;
    }

    static void order(Seq<AssetDescriptor> dependencies){
        // Arc pops the last dependency first. Leave smaller pages between the two large ones.
        int a = dependencies.indexOf(page -> first.equals(page.fileName));
        int b = dependencies.indexOf(page -> last.equals(page.fileName));
        if(a < 0 || b < 0) return;
        dependencies.swap(a, dependencies.size - 1);
        dependencies.swap(dependencies.indexOf(page -> last.equals(page.fileName)), 0);
    }

    @Override public TextureAtlas load(AssetManager assets, String name, Fi file, TextureAtlasParameter params){
        try{
            TextureAtlas atlas = super.load(assets, name, file, params);
            if(!complete) StartupTiming.atlas(System.nanoTime() - began, async, upload, pages, hits);
            return atlas;
        }finally{
            close();
        }
    }

    public void close(){
        complete = true;
        queue.close();
    }

    private final class Pages extends TextureLoader{
        Pages(FileHandleResolver resolver){
            super(resolver);
        }

        @Override public void loadAsync(AssetManager assets, String name, Fi file, TextureParameter params){
            long start = System.nanoTime();
            Pixmap pixels = params == null || params.textureData != null ? null : queue.take(name);
            if(pixels != null) hits++;
            if(!complete && uploadMode.usesRows(name) && params != null && params.texture == null && params.textureData == null){
                if(pixels == null) pixels = new Pixmap(file);
                params.textureData = new AtlasStorage(file, pixels, params.genMipMaps);
            }else if(pixels != null){
                params.textureData = new FileTextureData(file, pixels, params.genMipMaps);
            }
            try{
                super.loadAsync(assets, name, file, params);
            }finally{
                if(pixels != null) params.textureData = null;
                async += System.nanoTime() - start;
            }
        }

        @Override public Texture loadSync(AssetManager assets, String name, Fi file, TextureParameter params){
            long start = System.nanoTime();
            Texture texture = super.loadSync(assets, name, file, params);
            long elapsed = System.nanoTime() - start;
            upload += elapsed;
            if(!complete) StartupTiming.page(file.nameWithoutExtension(), elapsed, texture.getTextureData() instanceof AtlasStorage);
            pages++;
            if(parallel && !complete && name.equals(first)) submit(last);
            return texture;
        }
    }
}
