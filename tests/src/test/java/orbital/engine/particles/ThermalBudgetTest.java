package orbital.engine.particles;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ThermalBudgetTest{
    @Test void statusWorksWithoutForecast(){
        ThermalBudget b = new ThermalBudget();
        for(int level=0; level<=6; level++){
            b.sample(level, Float.NaN);
            assertEquals(new int[]{1400,1400,1050,700,350,350,350}[level], b.limit(1400));
        }
    }

    @Test void forecastAndRecoveryAreGradual(){
        ThermalBudget b = new ThermalBudget();
        b.sample(0,1.01f);
        assertEquals(250,b.limit(1000));
        for(int i=0; i<6; i++){
            b.sample(0,0.2f);
            assertEquals(new int[]{250,500,500,750,750,1000}[i],b.limit(1000));
        }
        b.sample(0,0.91f);
        assertEquals(500,b.limit(1000));
        b.sample(0,0.8f);
        b.sample(0,0.95f);
        b.sample(0,0.2f);
        assertEquals(500,b.limit(1000));
    }
}
