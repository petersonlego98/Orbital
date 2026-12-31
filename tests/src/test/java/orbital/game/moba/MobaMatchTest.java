package orbital.game.moba;

import orbital.game.Rules;
import orbital.game.moba.MobaMap.Tile;
import orbital.game.moba.MobaMatch.*;
import orbital.game.moba.MobaRoster.*;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class MobaMatchTest{
    private static final String[] groundUnits = {
        "dagger", "mace", "fortress", "scepter", "reign", "nova", "pulsar", "quasar", "vela", "corvus",
        "crawler", "atrax", "spiroct", "arkyid", "toxopid", "stell", "locus", "precept", "vanquish", "conquer",
        "merui", "cleroi", "anthicus", "tecta", "collaris", "elude", "renale", "latum"
    };
    /** Tier split of the MOBA roster: T1 minions, T2 jungle, T4 champions, T5 jungle monsters. */
    private static final String[] tier1 = {"dagger", "nova", "crawler", "stell", "merui", "elude"};
    private static final String[] tier2 = {"mace", "pulsar", "atrax", "locus", "cleroi"};
    private static final String[] tier4 = {"scepter", "vela", "arkyid", "vanquish", "tecta"};
    private static final String[] tier5 = {"reign", "corvus", "toxopid", "conquer", "collaris"};

    @Test void mapaSimetricoComTresRotasEJungla(){
        MobaMap map = MobaMap.standard();
        assertTrue(map.isSymmetric(), "mapa deve ser simetrico por rotacao de 180 graus");
        assertEquals(3, map.lanes.length);
        assertEquals(3, MobaMap.laneCount);
        for(int lane = 0; lane < 3; lane++){
            MobaMap.Lane l = map.lanes[lane];
            float[] start = l.at(0f), end = l.at(l.length);
            float[] blueCore = MobaMap.corePos(0), redCore = MobaMap.corePos(1);
            assertEquals(blueCore[0], start[0], 0.01f);
            assertEquals(blueCore[1], start[1], 0.01f);
            assertEquals(redCore[0], end[0], 0.01f);
            assertEquals(redCore[1], end[1], 0.01f);
        }
        //cada time: 9 torres, 3 inibidores e o nucleo
        for(int team = 0; team < 2; team++){
            int towers = 0, inhibitors = 0, cores = 0;
            for(MobaMap.Slot s : map.slotsOf(team)){
                if(s.kind.equals("tower")) towers++;
                if(s.kind.equals("inhibitor")) inhibitors++;
                if(s.kind.equals("core")) cores++;
            }
            assertEquals(9, towers);
            assertEquals(3, inhibitors);
            assertEquals(1, cores);
        }
        //a torre 1 e a externa (mais longe da base), a 3 e a interna
        for(int lane = 0; lane < 3; lane++){
            MobaMap.Lane l = map.lanes[lane];
            float t1 = -1, t3 = -1, inh = -1;
            for(MobaMap.Slot s : map.slotsOf(0)){
                if(s.lane != lane) continue;
                if(s.kind.equals("tower") && s.tier == 1) t1 = s.s;
                if(s.kind.equals("tower") && s.tier == 3) t3 = s.s;
                if(s.kind.equals("inhibitor")) inh = s.s;
            }
            assertTrue(inh < t3 && t3 < t1, "inibidor antes das torres, torre 3 antes da 1");
            assertTrue(t1 < l.length * 0.5f, "estruturas do time azul ficam no lado azul");
        }
        assertTrue(map.countTiles(Tile.lane) > 0);
        assertTrue(map.countTiles(Tile.jungle) > 0);
        assertTrue(map.countTiles(Tile.base) > 0);
        assertTrue(map.countTiles(Tile.wall) > 0);
        //campos da selva tambem espelhados
        assertEquals(4, map.camps.size());
        //6 covis de monstros T5: tres pares espelhados na selva, fora das rotas
        assertEquals(6, map.monsters.size());
        int centered = 0;
        for(MobaMap.MonsterSpot m : map.monsters){
            assertTrue(m.x > 3.5f && m.y > 3.5f && m.x < MobaMap.size - 3.5f && m.y < MobaMap.size - 3.5f, "covis dentro do mapa");
            if(Math.abs(m.x - MobaMap.size * 0.5f) < 0.001f && Math.abs(m.y - MobaMap.size * 0.5f) < 0.001f) centered++;
            assertEquals(Tile.jungle, map.tileAt((int)m.x, (int)m.y), "covis na selva em " + m.x + "," + m.y);
            for(MobaMap.Lane l : map.lanes){
                assertTrue(l.distanceTo(m.x, m.y) > MobaMap.laneHalfWidth + 1f, "covis fora da rota em " + m.x + "," + m.y);
            }
        }
        assertEquals(0, centered, "nenhum covil no centro exato: o centro fica em cima da rota do meio");
        //tres pares espelhados
        Set<String> pairs = new HashSet<>();
        for(MobaMap.MonsterSpot m : map.monsters){
            float tx = MobaMap.size - m.x, ty = MobaMap.size - m.y;
            assertTrue(map.monsters.stream().anyMatch(o -> Math.abs(o.x - tx) < 1e-3f && Math.abs(o.y - ty) < 1e-3f), "covis sem par espelhado");
            pairs.add(String.format("%.1f,%.1f|%.1f,%.1f", Math.min(m.x, tx), Math.min(m.y, ty), Math.max(m.x, tx), Math.max(m.y, ty)));
        }
        assertEquals(3, pairs.size(), "tres pares espelhados");
    }

    @Test void elencoSegueOsTiersDoCatalogo(){
        //os 28 modelos terrestres continuam sendo o catalogo usado pelo modo
        assertEquals(28, groundUnits.length);

        //campeoes: exatamente os cinco T4, um por funcao
        Set<String> champions = new HashSet<>();
        Set<Role> roles = new HashSet<>();
        for(ChampionDef def : MobaRoster.champions){
            assertTrue(champions.add(def.unit), "unidade repetida: " + def.unit);
            assertTrue(roles.add(def.role), "funcao repetida: " + def.role);
            assertTrue(Set.of(tier4).contains(def.unit), def.unit + " nao e T4");
            assertEquals(4, def.tier);
        }
        assertEquals(tier4.length, champions.size());
        assertEquals(Set.of(tier4), champions);
        assertEquals(Role.values().length, roles.size(), "o elenco cobre as cinco funcoes");
        //a composicao de cada time cobre as cinco funcoes e o meio tem um mago
        assertEquals(5, MobaRoster.composition.length);
        assertEquals(Role.mago, MobaRoster.composition[2]);
        assertEquals(0, MobaRoster.compositionLane[0]);
        assertEquals(1, MobaRoster.compositionLane[1]);

        //tropas: todas as variantes sao T1 e as seis unidades T1 aparecem
        Set<String> minionUnits = new HashSet<>();
        for(MinionDef def : MobaRoster.minions){
            assertTrue(def.variants.length > 0, def.type);
            for(String unit : def.variants){
                assertTrue(Set.of(tier1).contains(unit), def.type + " -> " + unit + " nao e T1");
                minionUnits.add(unit);
            }
            assertEquals(def.variants[0], def.unit);
        }
        assertEquals(Set.of(tier1), minionUnits, "todas as unidades T1 sao tropas");

        //selva: os pacotes usam as cinco unidades T2
        Set<String> campUnits = new HashSet<>();
        for(CampDef def : MobaRoster.bigCamp){
            assertTrue(Set.of(tier2).contains(def.unit), def.unit + " nao e T2");
            assertTrue(def.big);
            campUnits.add(def.unit);
        }
        for(CampDef def : MobaRoster.smallCamp){
            assertTrue(Set.of(tier2).contains(def.unit), def.unit + " nao e T2");
            assertFalse(def.big);
            campUnits.add(def.unit);
        }
        assertEquals(Set.of(tier2), campUnits, "todas as unidades T2 sao da selva");

        //monstros: as cinco unidades T5
        Set<String> monsterUnits = new HashSet<>();
        for(MonsterDef def : MobaRoster.monsters){
            assertTrue(Set.of(tier5).contains(def.unit), def.unit + " nao e T5");
            monsterUnits.add(def.unit);
        }
        assertEquals(Set.of(tier5), monsterUnits, "todas as unidades T5 sao monstros da selva");

        //T0 (neoplasma) e T3 ficam fora do modo
        Set<String> used = new HashSet<>();
        used.addAll(champions);
        used.addAll(minionUnits);
        used.addAll(campUnits);
        used.addAll(monsterUnits);
        for(String unit : new String[]{"renale", "latum", "fortress", "quasar", "spiroct", "precept", "anthicus"}){
            assertFalse(used.contains(unit), unit + " nao pertence ao MOBA");
        }
    }

    @Test void partidaIniciaComCincoPorTimeETrezeEstruturasPorTime(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 1L);
        assertEquals(10, m.champions.size());
        for(int team = 0; team < 2; team++){
            for(int slot = 0; slot < 5; slot++){
                Champion c = m.champion(team, slot);
                assertNotNull(c);
                assertEquals(team, c.team);
                assertEquals(MobaRoster.composition[slot], c.role);
                assertEquals(1, c.level);
                assertEquals(c.stats.health, c.maxHp, 0.001f);
                assertTrue(m.atFountain(c));
                assertTrue(Set.of(tier4).contains(c.unit), "campeao " + c.unit);
            }
        }
        assertEquals(26, m.structures.size());
        //4 acampamentos da selva, cada um um bando de creeps T2
        assertEquals(4, m.camps.stream().map(c -> c.spotIndex).distinct().count());
        assertEquals(2 * MobaRoster.bigCamp.length + 2 * MobaRoster.smallCamp.length, m.camps.size());
        for(Camp camp : m.camps) assertTrue(Set.of(tier2).contains(camp.unit), "camp " + camp.unit);
        //6 monstros T5 nos covis
        assertEquals(6, m.monsters.size());
        for(Monster monster : m.monsters) assertTrue(Set.of(tier5).contains(monster.unit), "monstro " + monster.unit);
        assertEquals(6, m.aliveMonsters());
        assertFalse(m.coreVulnerable(0));
        assertFalse(m.coreVulnerable(1));
        assertEquals(9, m.towersAlive(0));
        assertTrue(m.minions.isEmpty());
        assertTrue(m.reinforcements.isEmpty());
        assertFalse(m.over);
    }

    @Test void ondasPeriodicasAvancamEPeleiam(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 7L);
        //so as ondas: os campeoes ficam parados
        m.botsEnabled = false;
        //primeira onda aos 5 s
        m.update(4.9f);
        assertEquals(0, m.waveNumber);
        m.update(0.2f);
        assertEquals(1, m.waveNumber);
        //a coluna sai da base um minion de cada vez: em poucos segundos a onda esta inteira
        assertTrue(m.aliveMinions(0) >= 3, "a onda comeca a sair da base");
        for(int i = 0; i < 80 && m.aliveMinions(0) < 18; i++) m.update(0.1f);
        assertEquals(18, m.aliveMinions(0));
        assertEquals(18, m.aliveMinions(1));
        //toda tropa e uma unidade T1
        Set<String> seen = new HashSet<>();
        for(Minion mi : m.minions){
            assertTrue(Set.of(tier1).contains(mi.unit), "tropa " + mi.unit);
            seen.add(mi.unit);
        }
        assertTrue(seen.containsAll(Set.of("dagger", "crawler", "stell", "nova")), "variantes T1 nas ondas: " + seen);
        //as tropas andam em direcao ao nucleo inimigo
        Minion azul = null, vermelho = null;
        for(Minion mi : m.minions){
            if(mi.lane != 1) continue;
            if(azul == null && mi.team == 0) azul = mi;
            if(vermelho == null && mi.team == 1) vermelho = mi;
        }
        assertNotNull(azul);
        assertNotNull(vermelho);
        float p0 = azul.p, q0 = vermelho.p;
        for(int i = 0; i < 100; i++) m.update(0.1f);
        assertTrue(azul.p > p0, "tropa azul avanca no sentido crescente");
        assertTrue(vermelho.p < q0, "tropa vermelha avanca no sentido decrescente");
        // A coluna segue o líder. No mapa de 288 tiles ele leva cerca de 48 s até o meio.
        // Isolar o dano das tropas e exigir combate nos dois sentidos.
        for(Structure s : m.structures) if(s.isTower) s.damageMult = 0f;
        float deadline = MobaMatch.firstWaveDelay + m.map.lane(1).length / (2f * azul.speed) + 5f;
        boolean[] damaged = new boolean[2];
        while(m.time < deadline && !m.over && !(damaged[0] && damaged[1])){
            m.update(0.1f);
            for(Minion mi : m.minions){
                if(mi.lane == 1 && mi.wave == 1 && mi.alive && mi.hp < mi.maxHp - 0.01f) damaged[mi.team] = true;
            }
        }
        assertTrue(damaged[0] && damaged[1], "as duas colunas do meio devem trocar dano");
    }

    @Test void ultimoGolpeDaOuroEXpEPartilhaXp(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 3L);
        Champion a = m.champion(0, 0), b = m.champion(0, 1);
        Minion minion = new Minion();
        minion.team = 1;
        minion.def = MobaRoster.melee;
        minion.unit = MobaRoster.melee.unit;
        minion.x = 40f;
        minion.y = 40f;
        minion.maxHp = minion.hp = 480f;
        minion.armor = 5f;
        minion.gold = 20f;
        minion.xp = 35f;
        minion.alive = true;
        m.minions.add(minion);
        m.entities.add(minion);
        a.x = 41f;
        a.y = 40f;
        b.x = 42f;
        b.y = 40f;
        float goldA = a.gold, goldB = b.gold;
        m.dealDamage(minion, 10000f, a);
        assertFalse(minion.alive);
        assertEquals(goldA + 20f, a.gold, 0.01f, "ultimo golpe leva o ouro");
        assertEquals(goldB, b.gold, 0.01f, "quem so esta perto nao leva ouro");
        assertEquals(35f, a.xp, 0.01f, "ultimo golpe leva o xp cheio");
        assertEquals(35f * 0.7f, b.xp, 0.01f, "aliado perto leva 70% do xp");
    }

    @Test void abateDaOuroAssistenciaERespawn(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 5L);
        m.botsEnabled = false;
        Champion a = m.champion(0, 0), b = m.champion(0, 1), vitima = m.champion(1, 0);
        a.x = 31f; a.y = 30f;
        b.x = 32f; b.y = 30f;
        vitima.x = 30f; vitima.y = 30f;
        float goldA = a.gold, goldB = b.gold;
        m.dealDamage(vitima, 50f, b);
        assertTrue(vitima.alive);
        m.dealDamage(vitima, 100000f, a);
        assertFalse(vitima.alive);
        assertEquals(1, a.kills);
        assertEquals(1, b.assists);
        assertEquals(1, vitima.deaths);
        assertEquals(goldA + 300f, a.gold, 0.01f);
        assertEquals(goldB + 150f, b.gold, 0.01f);
        assertTrue(a.level >= 2, "abate da xp para subir de nivel");
        assertTrue(b.xp >= 80f);
        assertEquals(MobaMatch.respawnTime(1), vitima.respawnTimer, 0.001f);
        //renasce no poço do proprio time, com vida cheia
        m.update(MobaMatch.respawnTime(1) + 0.2f);
        assertTrue(vitima.alive);
        assertEquals(vitima.maxHp, vitima.hp, 0.001f);
        assertTrue(m.atFountain(vitima));
        //nivel sobe e da ponto de habilidade
        Champion c = m.champion(0, 2);
        int points = c.skillPoints;
        m.addXp(c, MobaMatch.xpToNext(1) + 1f);
        assertEquals(2, c.level);
        assertEquals(points + 1, c.skillPoints);
        assertTrue(c.maxHp > c.stats.health);
    }

    @Test void habilidadesItensENiveis(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 9L);
        Champion c = m.champion(0, 0);
        //itens: so na fonte, com ouro e vaga
        c.gold = 500f;
        float dmg = c.damageMult;
        assertTrue(m.buyItem(c, 0), "Lamina de Aco custa 350");
        assertEquals(1, c.items.size());
        assertEquals(150f, c.gold, 0.01f);
        assertEquals(dmg + 0.20f, c.damageMult, 0.01f);
        assertFalse(m.buyItem(c, 1), "sem ouro suficiente");
        c.x = 40f; c.y = 40f;
        c.gold = 2000f;
        assertFalse(m.buyItem(c, 1), "loja so na fonte");
        assertTrue(c.items.size() <= MobaRoster.itemSlots);
        //pontos de habilidade: Q no nivel 1, R so no nivel 6
        c.skillPoints = 1;
        assertTrue(m.spendSkillPoint(c, 0));
        assertEquals(1, c.abilityRank[0]);
        assertFalse(m.spendSkillPoint(c, 0), "sem pontos");
        c.skillPoints = 1;
        assertFalse(m.spendSkillPoint(c, 3), "ultimate exige nivel 6");
        int need = 0;
        for(int lvl = 1; lvl < 6; lvl++) need += MobaMatch.xpToNext(lvl);
        m.addXp(c, need);
        assertEquals(6, c.level);
        assertTrue(m.spendSkillPoint(c, 3));
        assertEquals(1, c.abilityRank[3]);
        //habilidade de dano consome cooldown e acerta o alvo
        Champion alvo = m.champion(1, 0);
        c.x = 30f; c.y = 30f;
        alvo.x = 31.5f; alvo.y = 30f;
        alvo.maxHp = alvo.hp = 2000f;
        float hpBefore = alvo.hp;
        c.abilityCd[0] = 0f;
        assertTrue(m.castAbility(c, 0, alvo));
        assertTrue(alvo.hp < hpBefore);
        assertTrue(c.abilityCd[0] > 0f);
        assertFalse(m.castAbility(c, 0, alvo), "em recarga");
        //escudo absorve dano antes da vida
        c.shield = 200f; c.shieldTime = 5f;
        float cHp = c.hp;
        m.dealDamage(c, 50f, alvo);
        assertEquals(cHp, c.hp, 0.001f);
        assertTrue(c.shield < 200f);
    }

    @Test void todasAsTorresAbremONucleoESomenteDestruirONucleoVence(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 11L);
        Champion atacante = m.champion(0, 0);
        Structure nucleo = m.core(1);
        float hpNucleo = nucleo.hp;
        assertEquals(0f, m.dealDamage(nucleo, 100000f, atacante), 0.001f, "nucleo protegido");
        assertEquals(hpNucleo, nucleo.hp, 0.001f);
        assertFalse(m.over);
        m.time = 3601f;
        m.update(MobaMatch.stepSeconds);
        assertFalse(m.over);
        Structure inibidor = m.structure(1, 1, "inhibitor", 0);
        m.dealDamage(inibidor, 100000f, atacante);
        assertFalse(inibidor.alive);
        assertFalse(m.coreVulnerable(1));
        for(Structure tower : m.structures){
            if(!tower.isTower || tower.team != 1) continue;
            assertEquals(0f, m.dealDamage(nucleo, 100000f, atacante));
            m.dealDamage(tower, 100000f, atacante);
        }
        assertFalse(m.over);
        assertEquals(9, m.towersDestroyed(1));
        assertTrue(m.coreVulnerable(1));
        assertTrue(m.inhibitorDestroyed(1, 1));
        assertFalse(m.inhibitorDestroyed(1, 0));
        m.dealDamage(nucleo, 100000f, atacante);
        assertFalse(nucleo.alive);
        assertTrue(m.over);
        assertEquals(0, m.winner);
    }

    @Test void torreDaPrioridadeAsTropasEDepoisAosCampeoes(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 13L);
        m.botsEnabled = false;
        Structure torre = m.structure(1, 1, "tower", 1);
        //so a torre externa do meio fica de pe, para medir so a prioridade dela
        for(Structure outra : m.structures){
            if(outra != torre && outra.team == 1 && !outra.isCore) outra.alive = false;
        }
        Champion invasor = m.champion(0, 0);
        invasor.x = torre.x + 9f;
        invasor.y = torre.y;
        Minion tropa = new Minion();
        tropa.team = 0;
        tropa.def = MobaRoster.melee;
        tropa.lane = 1;
        tropa.p = torre.p - 11f;
        tropa.lateral = 0f;
        tropa.maxHp = tropa.hp = 480f;
        tropa.armor = 0f;
        tropa.alive = true;
        float[] tpos = m.map.walkerPos(1, tropa.p, 0f);
        tropa.x = tpos[0];
        tropa.y = tpos[1];
        m.minions.add(tropa);
        m.entities.add(tropa);
        //a torre dispara um projetil: o dano so chega quando ele alcanca o alvo
        m.update(0.05f);
        assertFalse(m.projectiles.isEmpty(), "a torre dispara um projetil");
        assertEquals(480f, tropa.hp, 0.01f, "antes do projetil chegar a tropa ainda esta inteira");
        for(int i = 0; i < 12 && tropa.hp >= 480f; i++) m.update(0.05f);
        assertEquals(invasor.maxHp, invasor.hp, 0.01f, "torre atira na tropa primeiro");
        assertTrue(tropa.hp < 480f, "o projetil da torre acerta a tropa");
        //sem tropas na alcance, a torre mira o campeao
        tropa.alive = false;
        m.minions.remove(tropa);
        java.util.Arrays.fill(torre.weaponCd, 0f);
        float hpAntes = invasor.hp;
        for(int i = 0; i < 40 && invasor.hp >= hpAntes; i++) m.update(0.05f);
        assertTrue(invasor.hp < hpAntes);
    }

    @Test void monstrosT5SaoDominadosEViramReforcoDeRota(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 17L);
        m.botsEnabled = false;
        Champion azul = m.champion(0, 1);
        //o covil 4 fica na selva ao lado da rota do meio (124, 168)
        Monster centro = null;
        for(Monster monster : m.monsters){
            if(monster.spotIndex == 4) centro = monster;
        }
        assertNotNull(centro);
        assertEquals(124f, centro.x, 0.001f);
        assertEquals(168f, centro.y, 0.001f);
        assertEquals(1, m.nearestLane(centro.x, centro.y), "o covil 4 fica ao lado da rota do meio");

        //sem captura nao ha reforco para enviar
        assertFalse(m.deployReinforcement(0, 1));
        //dano de campeao desperta o monstro; abate-lo da ouro, xp e a captura para o time do abatedor
        float gold = azul.gold, hpAntes = centro.hp;
        m.dealDamage(centro, 500f, azul);
        assertTrue(centro.aggro, "o monstro reage quando atacado");
        assertTrue(centro.hp < hpAntes);
        m.dealDamage(centro, 1_000_000f, azul);
        assertFalse(centro.alive);
        assertEquals(azul.gold, gold + centro.gold, 0.01f, "abater o monstro da o ouro da definicao");
        assertEquals(1, m.capturedCount(0));
        assertEquals(0, m.capturedCount(1));
        assertEquals(0, centro.capturedBy);
        assertTrue(m.reinforcements.isEmpty(), "com bots desligados o reforco espera a ordem");
        assertEquals(0, m.reinforcementsSent);

        //enviar o reforco para a rota escolhida: nasce no nucleo azul e marcha pela rota
        assertTrue(m.deployReinforcement(0, 1));
        assertEquals(0, m.capturedCount(0));
        assertEquals(1, m.reinforcements.size());
        assertEquals(1, m.reinforcementsSent);
        Reinforcement r = m.reinforcements.get(0);
        assertEquals(0, r.team);
        assertEquals(centro.unit, r.unit);
        assertEquals(1, r.lane);
        assertEquals(centro.stats.health, r.maxHp, 0.001f);
        float p0 = r.p;
        for(int i = 0; i < 40; i++) m.update(0.1f);
        assertTrue(r.p > p0, "o reforco avanca pela rota");
        //uma tropa inimiga na frente do reforco e atacada
        Minion tropa = new Minion();
        tropa.id = 9001;
        tropa.team = 1;
        tropa.kind = "minion";
        tropa.def = MobaRoster.melee;
        tropa.unit = MobaRoster.melee.unit;
        tropa.lane = 1;
        tropa.p = r.p + 2.9f;
        tropa.lateral = 0f;
        tropa.maxHp = tropa.hp = 5000f;
        tropa.armor = 0f;
        tropa.range = 1.4f;
        tropa.alive = true;
        m.minions.add(tropa);
        m.entities.add(tropa);
        m.map.walkerPos(1, tropa.p, tropa.lateral);
        float[] pos = m.map.walkerPos(1, tropa.p, tropa.lateral);
        tropa.x = pos[0];
        tropa.y = pos[1];
        for(int i = 0; i < 40 && tropa.hp >= 5000f; i++) m.update(0.1f);
        assertTrue(tropa.hp < 5000f, "o reforco ataca as tropas inimigas");

        //o monstro renasce no covil depois do tempo de respawn, neutro de novo
        for(int i = 0; i < (int)(centro.def.respawn / 0.5f) + 2; i++) m.update(0.5f);
        assertTrue(centro.alive);
        assertEquals(centro.maxHp, centro.hp, 0.001f);
        assertEquals(-1, centro.capturedBy);
    }

    @Test void reforcoAtacaEstruturaESofreDanoDeTorre(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 19L);
        m.botsEnabled = false;
        Champion azul = m.champion(0, 0);
        Monster monster = m.monsters.get(0);
        m.dealDamage(monster, 1_000_000f, azul);
        assertTrue(m.deployReinforcement(0, 0));
        Reinforcement r = m.reinforcements.get(0);
        assertEquals(0, r.lane);
        //coloca o reforco colado na torre externa vermelha da rota de cima
        Structure torre = m.structure(1, 0, "tower", 1);
        r.p = torre.p - 1.2f;
        float[] pos = m.map.walkerPos(0, r.p, 0f);
        r.x = pos[0];
        r.y = pos[1];
        //as outras estruturas vermelhas da rota somem para isolar a torre
        for(Structure s : m.structures) if(s.team == 1 && s.lane == 0 && !s.isCore && s != torre) s.alive = false;
        float torreHp = torre.hp;
        float rHp = r.hp;
        for(int i = 0; i < 60; i++) m.update(0.1f);
        assertTrue(torre.hp < torreHp, "o reforco ataca a torre inimiga");
        assertTrue(r.hp < rHp, "a torre atira no reforco");
        //reforco abatido sai das listas
        m.dealDamage(r, 1_000_000f, m.champion(1, 0));
        assertFalse(r.alive);
        m.update(0.1f);
        assertTrue(m.reinforcements.isEmpty());
        assertFalse(m.entities.contains(r));
    }

    @Test void ondaSaiEmFilaNaLinhaDaRota(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 23L);
        m.botsEnabled = false;
        //observa cada minion no quadro em que aparece: nasce na linha central, na ordem da coluna
        Map<Integer, Float> bornLateral = new HashMap<>();
        Map<String, List<MinionDef>> order = new LinkedHashMap<>();
        Map<String, Minion> lastBorn = new HashMap<>();
        Map<String, Float> birthGap = new HashMap<>();
        for(int i = 0; i < 200 && bornLateral.size() < 36; i++){
            m.update(0.05f);
            for(Minion mi : m.minions){
                if(bornLateral.containsKey(mi.id)) continue;
                bornLateral.put(mi.id, mi.lateral);
                String key = mi.team + "/" + (int)mi.lane;
                List<MinionDef> defs = order.computeIfAbsent(key, k -> new ArrayList<>());
                defs.add(mi.def);
                Minion prev = lastBorn.put(key, mi);
                if(prev != null) birthGap.put(key + "#" + (defs.size() - 1), Math.abs(mi.p - prev.p));
            }
        }
        assertEquals(36, bornLateral.size(), "a primeira onda sai inteira: 6 por rota e por time");
        for(Map.Entry<Integer, Float> en : bornLateral.entrySet()){
            assertEquals(0f, en.getValue(), 1e-4f, "minion nasce na linha central da rota");
        }
        for(Map.Entry<String, List<MinionDef>> en : order.entrySet()){
            List<MinionDef> defs = en.getValue();
            assertEquals(6, defs.size(), en.getKey());
            for(int i = 0; i < 3; i++) assertSame(MobaRoster.melee, defs.get(i), "frente da coluna: melee");
            for(int i = 3; i < 6; i++) assertSame(MobaRoster.ranged, defs.get(i), "retaguarda da coluna: ranged");
            for(int i = 1; i < defs.size(); i++){
                float gap = birthGap.get(en.getKey() + "#" + i);
                //o quadro do nascimento já move a variante mais rápida (crawler), então o espaço
                //observado pode ficar um pouco abaixo de fileSpacing; o mínimo é o diâmetro
                assertTrue(gap >= 1.6f, "espaco de fila no nascimento: " + gap);
            }
        }
        //a fila se mantem enquanto avancam: nenhum aliado da mesma rota mais perto que a soma dos raios
        for(int step = 0; step < 40; step++){
            m.update(0.05f);
            for(Minion a : m.minions){
                if(!a.alive) continue;
                for(Minion b : m.minions){
                    if(b == a || !b.alive || b.team != a.team || b.lane != a.lane || b.id < a.id) continue;
                    float d = MobaMatch.dist(a, b);
                    assertTrue(d >= a.radius + b.radius - 0.02f, "minions sobrepostos: " + d);
                }
            }
        }
    }

    @Test void unidadesNaoSeSobrepoemNemEntramNasEstruturas(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 42L);
        int violations = 0;
        String first = null;
        for(int step = 0; step < 900; step++){ // 90 s com os bots
            m.update(0.1f);
            String v = overlapViolation(m);
            if(v != null){
                violations++;
                if(first == null) first = String.format("t=%.1fs %s", m.time, v);
            }
        }
        assertEquals(0, violations, "violacoes de colisao: " + first);
        assertTrue(m.shotsFired > 200, "a partida tem tiros: " + m.shotsFired);
        assertTrue(m.waveNumber >= 3, "as ondas saem a cada 30 s");
    }

    /** First overlap between two solid entities or a unit inside a wall tile, or null when the layout is clean. */
    private static String overlapViolation(MobaMatch m){
        List<Entity> solids = new ArrayList<>();
        for(Entity e : m.entities){
            if(e.alive && (e instanceof Structure || e instanceof Champion || e instanceof Minion || e instanceof Camp
                || e instanceof Monster || e instanceof Reinforcement)) solids.add(e);
        }
        for(Entity e : solids){
            if(!(e instanceof Structure) && m.map.tileAt((int)Math.floor(e.x), (int)Math.floor(e.y)) == Tile.wall){
                return e.kind + "#" + e.id + " dentro de parede em " + e.x + "," + e.y;
            }
        }
        for(int i = 0; i < solids.size(); i++){
            Entity a = solids.get(i);
            for(int j = i + 1; j < solids.size(); j++){
                Entity b = solids.get(j);
                float d = MobaMatch.dist(a, b);
                float min = a.radius + b.radius;
                if(d < min - 0.03f) return a.kind + "#" + a.id + " x " + b.kind + "#" + b.id + " d=" + d + " min=" + min;
            }
        }
        return null;
    }

    @Test void cadaUnidadeTemTiroEDanoSoChegaQuandoOProjetilChega(){
        //cobertura: toda unidade do elenco (T1, T2, T4, T5 e variantes) tem um tiro definido
        Set<String> units = new HashSet<>();
        for(MinionDef def : MobaRoster.minions) for(String unit : def.variants) units.add(unit);
        for(CampDef def : MobaRoster.bigCamp) units.add(def.unit);
        for(CampDef def : MobaRoster.smallCamp) units.add(def.unit);
        for(ChampionDef def : MobaRoster.champions) units.add(def.unit);
        for(MonsterDef def : MobaRoster.monsters) units.add(def.unit);
        for(String unit : units){
            MobaShots.Style style = MobaShots.styleFor(unit);
            assertNotNull(style, "unidade sem tiro: " + unit);
            assertTrue(style.width > 0f && style.length > 0f, "tiro invalido: " + unit);
        }
        assertEquals(21, units.size(), "T1 (6) + T2 (5) + T4 (5) + T5 (5)");
        //torres por tier usam o tiro da torre
        for(int tier = 1; tier <= 3; tier++){
            Projectile p = new Projectile();
            p.kind = "tower";
            p.tier = tier;
            assertNotNull(MobaShots.of(p));
        }
        //o dano de um tiro so e aplicado quando o projetil alcanca o alvo
        MobaMatch m = new MobaMatch(MobaMap.standard(), 29L);
        m.botsEnabled = false;
        Structure torre = m.structure(1, 1, "tower", 1);
        for(Structure outra : m.structures) if(outra != torre && outra.team == 1 && !outra.isCore) outra.alive = false;
        Champion alvo = m.champion(0, 0);
        alvo.x = torre.x + 10f;
        alvo.y = torre.y;
        alvo.maxHp = alvo.hp = 1000f;
        float hp = alvo.hp;
        m.update(0.05f);
        var missiles = m.projectiles.stream().filter(p -> p.source == torre).toList();
        assertEquals(1, missiles.size(), "primeiro missil da torre em voo");
        Projectile shot = missiles.get(0);
        assertEquals("tower", shot.kind);
        assertEquals(1, shot.tier);
        assertSame(alvo, shot.target);
        assertEquals(torre.weapons[0].bullet.damage, shot.damage, 0.01f);
        assertTrue(shot.total > 0.1f, "leva tempo para chegar");
        assertEquals(hp, alvo.hp, 0.01f, "dano so na chegada");
        for(int i = 0; i < 10 && alvo.hp >= hp; i++) m.update(0.05f);
        // Swarmer fires a volley with splash damage. Later missiles can still be flying.
        assertTrue(alvo.hp < hp, "o dano chega ao alvo");
        assertFalse(m.projectiles.contains(shot), "o primeiro missil saiu da lista ao atingir o alvo");
    }

    @Test void partidaCompletaComBotsTermina(){
        MobaMatch m = new MobaMatch(MobaMap.standard(), 42L);
        // Match the fixed simulation step used by MobaDialog and MobaRuntime.
        int steps = m.run(MobaMatch.stepSeconds, 10800f);
        assertTrue(!m.core(0).alive || !m.core(1).alive, "a vitória exige a queda do Núcleo");
        System.out.printf("MOBA: %.0fs simulados (%d passos), vencedor=%s, torres azul=%d vermelho=%d, abates azul=%d vermelho=%d, onda=%d, reforcos=%d%n",
            m.time, steps, m.winner < 0 ? "empate" : MobaMatch.teamName(m.winner), m.towersDestroyed(1), m.towersDestroyed(0),
            totalKills(m, 0), totalKills(m, 1), m.waveNumber, m.reinforcementsSent);
        assertTrue(m.over, "partida precisa terminar");
        assertTrue(m.winner == 0 || m.winner == 1, "sem empate");
        assertTrue(m.time > 60f);
        assertTrue(m.towersDestroyed(0) + m.towersDestroyed(1) > 0, "torres devem cair");
        int leveled = 0, bought = 0;
        for(Champion c : m.champions){
            if(c.level > 1) leveled++;
            if(!c.items.isEmpty()) bought++;
        }
        assertTrue(leveled >= 8, "campeoes sobem de nivel");
        assertTrue(bought >= 6, "campeoes compram itens");
        assertTrue(m.waveNumber >= 3, "ondas periodicas");
        assertTrue(m.reinforcementsSent >= 1, "os bots caçam monstros T5 e enviam reforcos");
    }

    private static int totalKills(MobaMatch m, int team){
        int n = 0;
        for(Champion c : m.champions) if(c.team == team) n += c.kills;
        return n;
    }

    @Test void regrasDoModoNaoAlteramOsOutrosModos(){
        Rules rules = new Rules();
        orbital.game.moba.MobaMode.applyRules(rules);
        assertEquals("moba", rules.modeName);
        assertSame(orbital.game.Gamemode.moba, rules.mode());
        assertTrue(rules.attackMode);
        assertFalse(rules.waves);
        assertFalse(rules.waveTimer);
        assertTrue(rules.disableUnitCap);
        assertFalse(rules.canGameOver);
        //os modos antigos continuam com o mesmo ordinal
        assertEquals(0, orbital.game.Gamemode.survival.ordinal());
        assertEquals(1, orbital.game.Gamemode.sandbox.ordinal());
        assertEquals(2, orbital.game.Gamemode.attack.ordinal());
        assertEquals(3, orbital.game.Gamemode.pvp.ordinal());
        assertEquals(4, orbital.game.Gamemode.editor.ordinal());
        assertEquals(5, orbital.game.Gamemode.testFeatures.ordinal());
        assertEquals(6, orbital.game.Gamemode.battleRoyale.ordinal());
        assertEquals(7, orbital.game.Gamemode.moba.ordinal());
        //e o modo moba nao e o modo de nenhuma regra comum
        Rules survival = orbital.game.Gamemode.survival.apply(new Rules());
        assertNotSame(orbital.game.Gamemode.moba, survival.mode());
        Rules br = orbital.game.Gamemode.battleRoyale.apply(new Rules());
        assertSame(orbital.game.Gamemode.battleRoyale, br.mode());
    }
}
