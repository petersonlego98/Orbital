import orbital.content.Items;
import orbital.game.GlobalInventory;
import orbital.game.Team;
import orbital.type.ItemSeq;
import orbital.world.modules.ItemModule;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies that construction can spend the core first and the global stash for the remainder. */
class GlobalInventoryTest{

    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @AfterEach
    void cleanUp(){
        GlobalInventory.items().clear();
        GlobalInventory.save();
    }

    @Test
    void constructionSpendsCoreBeforeGlobalStash(){
        ItemSeq stash = GlobalInventory.items();
        stash.add(Items.copper, 20);

        ItemModule core = new ItemModule();
        core.add(Items.copper, 5);

        assertTrue(GlobalInventory.canPay(core, Items.copper, 25, Team.sharded), "core plus stash must cover the cost");
        assertFalse(GlobalInventory.canPay(core, Items.copper, 26, Team.sharded), "a cost above both pools must fail");
        assertFalse(GlobalInventory.canPay(core, Items.copper, 25, Team.crux), "other teams must not spend the player's stash");

        GlobalInventory.spend(core, Items.copper, 25, Team.sharded);
        assertEquals(0, core.get(Items.copper), "the core is emptied first");
        assertEquals(0, stash.get(Items.copper), "the stash covers the rest");
    }
}
