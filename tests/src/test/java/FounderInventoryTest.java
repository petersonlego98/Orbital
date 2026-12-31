import orbital.service.FounderInventory;
import org.junit.jupiter.api.Test;
import static orbital.service.FounderInventory.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class FounderInventoryTest{
    private static final String app = "com.orbital.peterson";

    @Test void rejectsTestPackageAndProducts(){
        assertEquals(empty, FounderInventory.include(empty, app, app + ".foundertest", FounderInventory.product, true, false));
        assertEquals(empty, FounderInventory.include(empty, app, app, "founder_test", true, false));
        assertEquals(empty, FounderInventory.include(empty, app, app, "other", false, true));
    }

    @Test void playPurchaseStillNeedsServer(){
        assertEquals(unverified, FounderInventory.include(empty, app, app, FounderInventory.product, true, false));
        assertEquals(pending, FounderInventory.include(empty, app, app, FounderInventory.product, false, true));
        assertEquals(empty, FounderInventory.include(empty, app, app, FounderInventory.product, false, false));
    }

    @Test void orderingCannotMaskPurchase(){
        assertEquals(unverified, FounderInventory.include(pending, app, app, FounderInventory.product, true, false));
        assertEquals(unverified, FounderInventory.include(unverified, app, app, FounderInventory.product, false, true));
    }
}
