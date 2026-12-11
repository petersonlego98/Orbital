import arc.struct.*;
import orbital.content.*;
import orbital.type.*;
import orbital.world.*;
import orbital.world.blocks.environment.*;
import orbital.world.meta.BuildVisibility;
import org.junit.jupiter.api.*;

import java.util.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Levantamento (não é teste de comportamento): imprime o catálogo real de conteúdo carregado pelo
 * jogo — minérios, unidades, e tudo que está oculto, desativado ou fora do menu do jogador.
 */
class OcultoSurveyTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    @Test
    void survey(){
        //1. itens
        System.out.println("SURVEY-ITEMS total=" + content.items().size);
        for(Item item : content.items()){
            System.out.println("SURVEY-ITEM " + item.name
                + " hidden=" + item.hidden
                + " hardness=" + item.hardness
                + " rarity=" + ItemRarity.of(item)
                + " buildable=" + item.buildable);
        }

        //2. blocos de minério (overlay com drop)
        int oreCount = 0;
        for(Block block : content.blocks()){
            if(block == null || !block.isOverlay()) continue;
            if(block.itemDrop == null) continue;
            oreCount++;
            System.out.println("SURVEY-OREBLOCK " + block.name
                + " drop=" + block.itemDrop.name
                + " oreDefault=" + (block.asFloor() != null && block.asFloor().oreDefault)
                + " wallOre=" + (block.asFloor() != null && block.asFloor().wallOre)
                + " visibility=" + block.buildVisibility);
        }
        System.out.println("SURVEY-OREBLOCKS total=" + oreCount);

        //3. unidades
        int flying = 0, hovering = 0, hiddenUnits = 0, internal = 0;
        for(UnitType unit : content.units()){
            if(unit == null) continue;
            if(unit.flying) flying++;
            if(unit.hovering) hovering++;
            if(unit.hidden) hiddenUnits++;
            if(unit.internal) internal++;
            System.out.println("SURVEY-UNIT " + unit.name
                + " flying=" + unit.flying
                + " hovering=" + unit.hovering
                + " hidden=" + unit.hidden
                + " internal=" + unit.internal
                + " tier=" + unit.tier
                + " enemy=" + unit.isEnemy);
        }
        System.out.println("SURVEY-UNITS total=" + content.units().size
            + " flying=" + flying + " hovering=" + hovering
            + " hidden=" + hiddenUnits + " internal=" + internal);

        //4. blocos ocultos / moduleOnly / fora do editor
        int hiddenBlocks = 0, moduleOnly = 0, notInEditor = 0;
        Map<String, Integer> hiddenByCat = new TreeMap<>();
        for(Block block : content.blocks()){
            if(block == null) continue;
            if(block.buildVisibility == BuildVisibility.hidden){
                hiddenBlocks++;
                hiddenByCat.merge(block.category.name(), 1, Integer::sum);
            }
            if(block.moduleOnly) moduleOnly++;
            if(!block.inEditor) notInEditor++;
        }
        System.out.println("SURVEY-BLOCKS total=" + content.blocks().size
            + " hidden=" + hiddenBlocks + " moduleOnly=" + moduleOnly + " notInEditor=" + notInEditor);
        hiddenByCat.forEach((cat, n) -> System.out.println("SURVEY-HIDDEN-CAT " + cat + " " + n));

        //5. líquidos e climas ocultos
        for(var liquid : content.liquids()){
            if(liquid.hidden) System.out.println("SURVEY-HIDDEN-LIQUID " + liquid.name);
        }
        for(var weather : content.weathers()){
            if(weather.hidden) System.out.println("SURVEY-HIDDEN-WEATHER " + weather.name);
        }

        //6. blocos visíveis no menu (construíveis) por categoria
        Map<String, Integer> visibleByCat = new TreeMap<>();
        Map<String, Integer> totalByCat = new TreeMap<>();
        Map<String, Integer> hiddenCatTotal = new TreeMap<>();
        for(Block block : content.blocks()){
            if(block == null) continue;
            totalByCat.merge(block.category.name(), 1, Integer::sum);
            if(block.buildVisibility == BuildVisibility.shown){
                visibleByCat.merge(block.category.name(), 1, Integer::sum);
            }else{
                hiddenCatTotal.merge(block.category.name(), 1, Integer::sum);
            }
        }
        visibleByCat.forEach((cat, n) -> System.out.println("SURVEY-VISIBLE-CAT " + cat + " " + n
            + " of " + totalByCat.getOrDefault(cat, 0)));
        hiddenCatTotal.forEach((cat, n) -> System.out.println("SURVEY-HIDDEN-TOTAL " + cat + " " + n));

        //7. fábricas: quais ainda podem ser construídas e quais unidades elas entregam
        for(Block block : content.blocks()){
            if(block == null) continue;
            if(block.name.contains("factory") || block.name.contains("fabricator") || block.name.contains("reconstructor")){
                System.out.println("SURVEY-FACTORY " + block.name
                    + " visibility=" + (block.buildVisibility == BuildVisibility.shown ? "shown" : "hidden")
                    + " moduleOnly=" + block.moduleOnly);
            }
        }

        //8. blocos visíveis: sempre desbloqueados vs dependentes de pesquisa
        int visibleAlways = 0, visibleLocked = 0;
        List<String> lockedNames = new ArrayList<>();
        for(Block block : content.blocks()){
            if(block == null || block.buildVisibility != BuildVisibility.shown) continue;
            if(block.alwaysUnlocked || block.unlocked()) visibleAlways++;
            else{
                visibleLocked++;
                lockedNames.add(block.name);
            }
        }
        System.out.println("SURVEY-UNLOCK visibleAlwaysUnlocked=" + visibleAlways
            + " visibleNeedingResearch=" + visibleLocked);
        Collections.sort(lockedNames);
        System.out.println("SURVEY-UNLOCK-NEEDS-RESEARCH " + lockedNames);

        //9. unidades que o jogador consegue construir: planos das fábricas visíveis
        Set<String> buildable = new LinkedHashSet<>();
        for(Block block : content.blocks()){
            if(block == null) continue;
            if(block.buildVisibility != BuildVisibility.shown) continue;
            if(block instanceof orbital.world.blocks.units.UnitFactory factory){
                for(var plan : factory.plans) buildable.add(plan.unit.name);
                for(var unit : factory.evolutionUnits) buildable.add(unit.name);
            }
        }
        System.out.println("SURVEY-BUILDABLE-UNITS " + buildable);

        //10. unidades aéreas/hover reachable vs not
        Set<String> flyingSet = new LinkedHashSet<>();
        for(UnitType unit : content.units()){
            if(unit == null || (!unit.flying && !unit.hovering)) continue;
            if(unit.hidden || unit.internal) continue;
            flyingSet.add(unit.name);
        }
        Set<String> flyingUnreachable = new LinkedHashSet<>(flyingSet);
        flyingUnreachable.removeAll(buildable);
        System.out.println("SURVEY-FLYING-NOT-BUILDABLE " + flyingUnreachable);

        //11. blocos ocultos por categoria, com nomes
        Map<String, List<String>> hiddenNames = new TreeMap<>();
        for(Block block : content.blocks()){
            if(block == null || block.buildVisibility == BuildVisibility.shown) continue;
            hiddenNames.computeIfAbsent(block.category.name(), k -> new ArrayList<>()).add(block.name
                + (block.moduleOnly ? "[modulo]" : ""));
        }
        hiddenNames.forEach((cat, names) -> {
            Collections.sort(names);
            System.out.println("SURVEY-HIDDEN-LIST " + cat + " (" + names.size() + ") " + names);
        });

        //12. distribuição: separar terreno (floor) de construções reais
        int distFloor = 0, distBuilding = 0;
        List<String> distBuildings = new ArrayList<>();
        for(Block block : content.blocks()){
            if(block == null || block.category != orbital.type.Category.distribution) continue;
            if(block instanceof orbital.world.blocks.environment.Floor) distFloor++;
            else{
                distBuilding++;
                distBuildings.add(block.name + "(" + (block.buildVisibility == BuildVisibility.shown ? "visivel" : "oculto") + ")");
            }
        }
        Collections.sort(distBuildings);
        System.out.println("SURVEY-DIST floors=" + distFloor + " construcoes=" + distBuilding + " " + distBuildings);

        //13. GameService: transporte disponível
        //14. quantos blocos visíveis o auto-unlock libera no primeiro dia (ponto fixo)
        Set<String> unlockedSet = new HashSet<>();
        boolean changed = true;
        int rounds = 0;
        while(changed && rounds < 20){
            changed = false;
            rounds++;
            for(var node : orbital.content.TechTree.all){
                if(unlockedSet.contains(node.content.name)) continue;
                boolean parentOk = node.parent == null || unlockedSet.contains(node.parent.content.name)
                    || node.parent.content.alwaysUnlocked;
                boolean objectivesOk = !node.objectives.contains(o -> !o.complete());
                if(parentOk && node.requirements.length == 0 && objectivesOk){
                    unlockedSet.add(node.content.name);
                    changed = true;
                }
            }
        }
        int visibleAuto = 0;
        List<String> visibleNotAuto = new ArrayList<>();
        for(Block block : content.blocks()){
            if(block == null || block.buildVisibility != BuildVisibility.shown) continue;
            if(block.alwaysUnlocked || unlockedSet.contains(block.name)) visibleAuto++;
            else visibleNotAuto.add(block.name);
        }
        Collections.sort(visibleNotAuto);
        System.out.println("SURVEY-AUTOUNLOCK visibleLiberosNoDia1=" + visibleAuto
            + " visiveisAindaTrancados=" + visibleNotAuto.size() + " rounds=" + rounds);
        System.out.println("SURVEY-AUTOUNLOCK-LIST " + visibleNotAuto);

        System.out.println("SURVEY-END");
    }
}
