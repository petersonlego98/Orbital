import arc.struct.Seq;
import orbital.content.Blocks;
import orbital.world.Block;
import orbital.world.blocks.environment.Floor;
import orbital.type.Category;
import orbital.type.SupportModuleCategory;
import orbital.world.meta.BuildVisibility;
import org.junit.jupiter.api.*;

import static orbital.Vars.content;
import static org.junit.jupiter.api.Assertions.*;

/** Contrato da visibilidade das construções de distribuição: construíveis de novo, com support modules marcados. */
class DistributionVisibilityTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void distributionBuildingsAreBuildableAgain(){
        int count = 0;
        for(Block block : content.blocks()){
            if(block == null || block.category != Category.distribution || block instanceof Floor) continue;
            count++;
            if(SupportModuleCategory.isSupport(block)){
                assertTrue(block.moduleOnly, block.name + " is a support module and must be marked moduleOnly");
            }
        }
        assertTrue(count > 10, "the distribution category has several buildings");

        //core distribution blocks are buildable again: markDistributionModuleOnly only flags support modules, it does not hide them
        for(Block block : Seq.with(Blocks.conveyor, Blocks.titaniumConveyor, Blocks.plastaniumConveyor, Blocks.armoredConveyor,
            Blocks.router, Blocks.junction, Blocks.overflowGate, Blocks.underflowGate, Blocks.duct, Blocks.ductRouter,
            Blocks.ductBridge, Blocks.ductUnloader, Blocks.itemBridge, Blocks.sorter, Blocks.invertedSorter,
            Blocks.liquidJunction, Blocks.liquidRouter)){
            assertNotSame(BuildVisibility.hidden, block.buildVisibility, block.name + " must stay visible in the build menu");
        }
    }

    @Test
    void otherCategoriesKeepTheirVisibility(){
        assertNotSame(BuildVisibility.hidden, Blocks.solarPanel.buildVisibility);
        assertNotSame(BuildVisibility.hidden, Blocks.coreShard.buildVisibility);
    }
}
