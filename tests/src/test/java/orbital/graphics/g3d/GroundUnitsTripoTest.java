package orbital.graphics.g3d;

import arc.Core;
import arc.files.Fi;
import orbital.graphics.g3d.GroundUnits3D.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Guarda os modelos unicos das unidades melhoradas no Tripo 3D (tools/unidades_tripo_para_jogo.py):
 * corpo unit3d-&lt;nome&gt;.o3d + textura, contorno unit3d-&lt;nome&gt;-contorno.o3d, mesma caixa
 * para os dois, contorno com as faces invertidas e escala pelo tamanho do sprite montado.
 */
class GroundUnitsTripoTest{
    /** triangulos do corpo e do contorno de cada unidade (modelos_tripo/melhorados/indice.csv). */
    private static final Map<String, int[]> expected = new LinkedHashMap<>();
    static{
        int[][] t = {
            {4784, 5000}, {28048, 4531}, {12538, 5000}, {23567, 4828}, {21438, 5000}, {29585, 4553}, {27184, 4815},
            {31054, 4754}, {28471, 4436}, {16000, 5000}, {3394, 5000}, {30625, 4868}, {25778, 5000}, {20307, 5000},
            {25909, 5000}, {26348, 4068}, {29775, 4067}, {21467, 3537}, {24160, 4052}, {15999, 4998}, {24539, 4988},
            {25246, 5000}, {21239, 5000}, {25227, 4959}, {15999, 5000}, {6216, 5000}, {27600, 5000}, {25182, 5000}
        };
        String[] nomes = {
            "dagger", "mace", "fortress", "scepter", "reign", "nova", "pulsar", "quasar", "vela", "corvus", "crawler",
            "atrax", "spiroct", "arkyid", "toxopid", "stell", "locus", "precept", "vanquish", "conquer", "merui",
            "cleroi", "anthicus", "tecta", "collaris", "elude", "renale", "latum"
        };
        for(int i = 0; i < nomes.length; i++) expected.put(nomes[i], t[i]);
    }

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

    @Test void todaUnidadeTemModeloUnicoComTexturaEContorno() throws Exception{
        GroundUnits3D.load();
        assertEquals(expected.size(), GroundUnits3D.all().size);
        for(Unit u : GroundUnits3D.all()){
            Tripo m = u.tripo;
            assertNotNull(m, u.name + " sem modelo unico");
            assertEquals("unit3d-" + u.name, m.model);
            assertEquals(m.model + "-contorno", m.outline);
            assertTrue(m.w > 0 && m.h > 0, u.name);
            assertEquals(Math.max(m.w, m.h), m.size(), 0.001f);

            Fi o3d = Core.files.internal("models/" + m.model + ".o3d");
            Fi png = Core.files.internal("models/" + m.model + ".png");
            Fi hull = Core.files.internal("models/" + m.outline + ".o3d");
            assertTrue(o3d.exists(), m.model + ".o3d ausente");
            assertTrue(png.exists(), m.model + ".png ausente");
            assertTrue(hull.exists(), m.outline + ".o3d ausente");

            ModelGeometry corpo = new ModelGeometry(m.model, 1f, 1f);
            ModelGeometry contorno = new ModelGeometry(m.outline, 1f, 1f);
            assertTrue(corpo.extent.x > 0 && corpo.extent.y > 0 && corpo.extent.z > 0, u.name);
            assertTrue(contorno.extent.x > 0 && contorno.extent.y > 0 && contorno.extent.z > 0, u.name);

            int[] tris = expected.get(u.name);
            assertEquals(tris[0], corpo.count / 3, u.name + " triangulos do corpo");
            assertEquals(tris[1], contorno.count / 3, u.name + " triangulos do contorno");

            BufferedImage tex = ImageIO.read(new File(png.path()));
            assertNotNull(tex, m.model + ".png invalido");
            int tw = tex.getWidth(), th = tex.getHeight();
            assertTrue(tw >= 64 && th >= 64 && tw <= 512 && th <= 512, u.name + " textura " + tw + "x" + th);
            assertEquals(tw & (tw - 1), 0, u.name + " largura da textura nao e potencia de dois");
            assertEquals(th & (th - 1), 0, u.name + " altura da textura nao e potencia de dois");
        }
    }

    @Test void contornoEncaixaNoCorpoPelaMesmaCaixa(){
        GroundUnits3D.load();
        for(Unit u : GroundUnits3D.all()){
            ModelGeometry corpo = new ModelGeometry(u.tripo.model, 1f, 1f);
            ModelGeometry contorno = new ModelGeometry(u.tripo.outline, 1f, 1f);
            // mesma meia-extensao nos dois arquivos: a mesma matriz encaixa o contorno no corpo
            assertEquals(corpo.extent.x, contorno.extent.x, 1e-6f, u.name + " extent.x");
            assertEquals(corpo.extent.y, contorno.extent.y, 1e-6f, u.name + " extent.y");
            assertEquals(corpo.extent.z, contorno.extent.z, 1e-6f, u.name + " extent.z");
            // o lado maior do modelo e 1 (meia-extensao 0,5)
            float maior = Math.max(corpo.extent.x, Math.max(corpo.extent.y, corpo.extent.z));
            assertEquals(0.5f, maior, 1e-4f, u.name + " lado maior");
        }
    }

    @Test void contornoTemFacesInvertidasECorpoParaFora(){
        GroundUnits3D.load();
        for(Unit u : GroundUnits3D.all()){
            double corpo = volume(new ModelGeometry(u.tripo.model, 1f, 1f));
            double contorno = volume(new ModelGeometry(u.tripo.outline, 1f, 1f));
            assertTrue(corpo > 0, u.name + " corpo com faces invertidas (volume " + corpo + ")");
            assertTrue(contorno < 0, u.name + " contorno sem faces invertidas (volume " + contorno + ")");
        }
    }

    @Test void escalaDoModeloBateComOSpriteMontado(){
        GroundUnits3D.load();
        for(Unit u : GroundUnits3D.all()){
            ModelGeometry corpo = new ModelGeometry(u.tripo.model, 1f, 1f);
            float razaoModelo = corpo.extent.x / corpo.extent.z;
            float razaoSprite = u.tripo.w / (float)u.tripo.h;
            assertEquals(razaoSprite, razaoModelo, razaoSprite * 0.05f, u.name + " proporcao largura/comprimento");
            // o modelo montado e mais alto que largo? nao: altura nunca passa do maior lado horizontal
            assertTrue(corpo.extent.y <= 0.5f + 1e-4f, u.name + " altura maior que o lado maior");
        }
    }

    /** volume assinado: positivo com as faces para fora, negativo com as faces invertidas. */
    private static double volume(ModelGeometry g){
        double soma = 0;
        for(int i = 0; i + 2 < g.count; i += 3){
            int a = i * 9, b = (i + 1) * 9, c = (i + 2) * 9;
            double ax = g.vertices[a], ay = g.vertices[a + 1], az = g.vertices[a + 2];
            double bx = g.vertices[b], by = g.vertices[b + 1], bz = g.vertices[b + 2];
            double cx = g.vertices[c], cy = g.vertices[c + 1], cz = g.vertices[c + 2];
            soma += ax * (by * cz - bz * cy) + ay * (bz * cx - bx * cz) + az * (bx * cy - by * cx);
        }
        return soma / 6.0;
    }
}
