package orbital.graphics.g3d;

import arc.Core;
import arc.files.Fi;
import orbital.graphics.g3d.GroundUnits3D.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.LinkedHashSet;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/** Guarda o catalogo das unidades terrestres 3D (modelos fieis gerados por tools/unidades_terrestres_3d.py). */
class GroundUnits3DTest{
    private static final String[] expected = {
        "dagger", "mace", "fortress", "scepter", "reign", "nova", "pulsar", "quasar", "vela", "corvus",
        "crawler", "atrax", "spiroct", "arkyid", "toxopid", "stell", "locus", "precept", "vanquish", "conquer",
        "merui", "cleroi", "anthicus", "tecta", "collaris", "elude", "renale", "latum"
    };

    private arc.Files oldFiles;

    @BeforeEach
    void mockFiles(){
        oldFiles = Core.files;
        Core.files = new arc.mock.MockFiles(){
            @Override public Fi internal(String path){ return new Fi(path); }
        };
        GroundUnits3D.clear();
    }

    @AfterEach
    void restore(){
        GroundUnits3D.clear();
        Core.files = oldFiles;
    }

    private static Set<Part> parts(Unit u){
        Set<Part> out = new LinkedHashSet<>();
        for(Part p : new Part[]{u.body, u.base, u.leg, u.legBase, u.joint, u.jointBase, u.foot, u.treads}) if(p != null) out.add(p);
        for(Part p : u.segments) out.add(p);
        for(Part p : u.weapons) out.add(p);
        return out;
    }

    @Test void catalogoTemAs28UnidadesTerrestres(){
        GroundUnits3D.load();
        assertEquals(GroundUnits3D.spriteScale, GroundUnits3D.scale());
        assertEquals(4, GroundUnits3D.scale());
        assertEquals(expected.length, GroundUnits3D.all().size);
        for(String name : expected){
            Unit u = GroundUnits3D.get(name);
            assertNotNull(u, name);
            assertEquals(name, u.name);
            assertTrue(Set.of("mech", "tank", "legs", "hover", "crawl").contains(u.kind), name + " kind=" + u.kind);
            assertTrue(u.tier >= (u.kind.equals("crawl") ? 0 : 1), name);
            assertTrue(u.hitSize > 0 && u.health > 0, name);
            assertFalse(u.sprites.isEmpty(), name);
            assertTrue(u.body != null || !u.segments.isEmpty(), name);
            if(u.kind.equals("legs")) assertTrue(u.legCount >= 4, name);
            if(u.kind.equals("crawl")) assertTrue(u.segments.size >= 3, name);
        }
    }

    @Test void todaPecaTemModeloTriangulosETexturaNoTamanhoDoSprite() throws Exception{
        GroundUnits3D.load();
        Set<String> models = new LinkedHashSet<>();
        for(Unit u : GroundUnits3D.all()){
            for(Part p : parts(u)){
                assertTrue(p.model.startsWith("unit-"), p.model);
                assertNotNull(p.sprite);
                assertTrue(p.w > 0 && p.h > 0, p.model);
                Fi o3d = Core.files.internal("models/" + p.model + ".o3d");
                Fi png = Core.files.internal("models/" + p.model + ".png");
                assertTrue(o3d.exists(), p.model + ".o3d ausente");
                assertTrue(png.exists(), p.model + ".png ausente");
                ModelGeometry geometry = new ModelGeometry(p.model, 1f, 1f);
                assertTrue(geometry.count > 0, p.model);
                assertTrue(geometry.extent.x > 0 && geometry.extent.y > 0 && geometry.extent.z > 0, p.model);
                BufferedImage tex = ImageIO.read(new File(png.path()));
                assertNotNull(tex, p.model + ".png invalido");
                assertEquals(p.w, tex.getWidth(), p.model + " largura");
                assertEquals(p.h, tex.getHeight(), p.model + " altura");
                models.add(p.model);
            }
        }
        assertEquals(119, models.size(), "modelos distintos");
    }

    @Test void armasUsamPixelsDoSpriteEEspelhamento(){
        GroundUnits3D.load();
        Unit dagger = GroundUnits3D.get("dagger");
        assertEquals(1, dagger.weapons.size);
        assertEquals(16f, dagger.weapons.first().x, 0.001f);
        assertEquals(8f, dagger.weapons.first().y, 0.001f);
        assertTrue(dagger.weapons.first().mirror);

        assertEquals(3, GroundUnits3D.get("scepter").weapons.size);
        assertEquals(3, GroundUnits3D.get("vanquish").weapons.size);
        assertEquals(4, GroundUnits3D.get("arkyid").weapons.size);
        assertEquals(0, GroundUnits3D.get("vela").weapons.size);
        assertEquals(0, GroundUnits3D.get("corvus").weapons.size);
        assertEquals(0, GroundUnits3D.get("crawler").weapons.size);

        Unit toxopid = GroundUnits3D.get("toxopid");
        Weapon cannon = toxopid.weapons.peek();
        assertFalse(cannon.mirror, "canhao central nao espelha");
        assertEquals(-56f, cannon.y, 0.001f);

        Unit elude = GroundUnits3D.get("elude");
        assertEquals(-35f, elude.weapons.first().baseRotation, 0.001f);

        assertEquals(3, GroundUnits3D.get("renale").segments.size);
        assertEquals(4, GroundUnits3D.get("latum").segments.size);
    }

    @Test void shaderSemLuzExisteEPreservaACor(){
        Fi vert = Core.files.internal("shaders/unit3d.vert");
        Fi frag = Core.files.internal("shaders/unit3d.frag");
        assertTrue(vert.exists() && frag.exists());
        String f = frag.readString();
        assertTrue(f.contains("u_tint") && f.contains("u_alpha"), "fragmento deve ser textura x cor, sem iluminacao");
        assertFalse(f.contains("dot("), "sem calculo de luz");
    }
}
