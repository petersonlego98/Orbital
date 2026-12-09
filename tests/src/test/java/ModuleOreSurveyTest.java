import orbital.content.*;
import orbital.game.ModuleLevels;
import orbital.type.*;
import orbital.world.Block;
import orbital.world.blocks.defense.turrets.Turret;
import orbital.world.blocks.production.Drill;
import org.junit.jupiter.api.*;

import java.util.*;

import static orbital.Vars.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Levantamento (não é teste de comportamento): imprime, por categoria de módulo (armas,
 * suporte, broca/mineração, casco) e para os grupos de armas nativas, quais minérios cada
 * categoria realmente consome — contagem de blocos que usam, soma dos requisitos de
 * pesquisa, soma dos requisitos de construção/instalação e custo total de upgrade até o
 * nível máximo via {@link ModuleLevels#cost}.
 */
class ModuleOreSurveyTest{
    @BeforeAll
    static void setup(){
        ApplicationTests.launchApplication(false);
    }

    /** Mesma classificação da tela de pesquisa de módulos. */
    private static String categoryOf(Block block){
        SupportModuleCategory support = SupportModuleCategory.of(block);
        if(support == SupportModuleCategory.mining) return "broca";
        if(support == SupportModuleCategory.armor) return "casco";
        if(block instanceof Turret || support == null) return "arma";
        return "suporte";
    }

    private static class Totals{
        Map<Item, Integer> blocksUsing = new TreeMap<>(Comparator.comparing(i -> i.name));
        Map<Item, Integer> researchBase = new TreeMap<>(Comparator.comparing(i -> i.name));
        Map<Item, Integer> buildReq = new TreeMap<>(Comparator.comparing(i -> i.name));
        Map<Item, Integer> toMax = new TreeMap<>(Comparator.comparing(i -> i.name));
    }

    private static void addAll(Map<Item, Integer> into, Iterable<ItemStack> stacks){
        for(ItemStack stack : stacks) into.merge(stack.item, stack.amount, Integer::sum);
    }

    private static void printCategory(String name, List<Block> blocks){
        Totals t = new Totals();
        for(Block block : blocks){
            Set<Item> used = new HashSet<>();
            if(block.researchRequirements() != null) for(ItemStack s : block.researchRequirements()) used.add(s.item);
            if(block.requirements != null) for(ItemStack s : block.requirements) used.add(s.item);
            for(Item item : used) t.blocksUsing.merge(item, 1, Integer::sum);
            if(block.researchRequirements() != null) addAll(t.researchBase, Arrays.asList(block.researchRequirements()));
            if(block.requirements != null) addAll(t.buildReq, Arrays.asList(block.requirements));
            for(int level = 2; level <= ModuleLevels.maxLevel; level++) addAll(t.toMax, ModuleLevels.cost(block, level));
        }

        System.out.println("SURVEY-CATEGORY " + name + " blocks=" + blocks.size());
        List<Item> items = new ArrayList<>(t.toMax.keySet());
        items.sort((a, b) -> Integer.compare(t.toMax.getOrDefault(b, 0), t.toMax.getOrDefault(a, 0)));
        for(Item item : items){
            System.out.println("SURVEY-ORE " + name + " " + item.name
                + " blocksUsing=" + t.blocksUsing.getOrDefault(item, 0)
                + " researchBase=" + t.researchBase.getOrDefault(item, 0)
                + " buildReq=" + t.buildReq.getOrDefault(item, 0)
                + " toMax=" + t.toMax.getOrDefault(item, 0));
        }
        System.out.println("SURVEY-BLOCKS " + name + " " + blocks.stream().map(b -> b.name).sorted().toList());
    }

    @Test
    void surveyModuleOreUsageByCategory(){
        Map<String, List<Block>> byCat = new TreeMap<>();
        for(Block block : content.blocks()){
            if(block == null || !block.moduleOnly) continue;
            byCat.computeIfAbsent(categoryOf(block), k -> new ArrayList<>()).add(block);
        }

        assertFalse(byCat.getOrDefault("arma", List.of()).isEmpty(), "weapon modules must exist");
        assertFalse(byCat.getOrDefault("suporte", List.of()).isEmpty(), "support modules must exist");
        assertFalse(byCat.getOrDefault("broca", List.of()).isEmpty(), "drill modules must exist");

        System.out.println("SURVEY-BEGIN");
        for(String cat : List.of("arma", "suporte", "broca", "casco")){
            printCategory(cat, byCat.getOrDefault(cat, List.of()));
        }

        //native hull weapons: synthetic copper/lead recipes from ModuleLevels.cost(null, level)
        Map<Item, Integer> nativeToMax = new TreeMap<>(Comparator.comparing(i -> i.name));
        int groups = 0;
        for(WeaponModules.Group group : WeaponModules.groups()){
            groups++;
            for(int level = 2; level <= ModuleLevels.maxLevel; level++) addAll(nativeToMax, ModuleLevels.cost(null, level));
        }
        System.out.println("SURVEY-CATEGORY armas-nativas groups=" + groups);
        nativeToMax.forEach((item, amount) ->
            System.out.println("SURVEY-ORE armas-nativas " + item.name + " toMax=" + amount));

        //placeable drill buildings that are not modules (sanity: in this fork drills are modules)
        long placeableDrills = 0;
        for(Block block : content.blocks()) if(block instanceof Drill && !block.moduleOnly) placeableDrills++;
        System.out.println("SURVEY-ORE brocas-construtiveis count=" + placeableDrills);
        System.out.println("SURVEY-END");
    }
}
