package com.example.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Deterministic comparison of candidate priorities. Rank data: wowcalc.net/en/forever/wiki/spells/shaman.
 * Each row is trainer level, mana, mean direct damage (or damage per Magma pulse), total periodic damage.
 * Time is in half-second steps. All policies see identical targets and resource budgets.
 */
public final class EnhancementRotation {
    private EnhancementRotation() {}
    private static final int[][] EARTH = {{4,30,22},{8,50,39},{14,85,71},{24,145,135},{36,240,248},{48,345,391},{60,450,531}};
    private static final int[][] FLAME = {{10,55,29,28},{18,95,56,48},{28,160,101,96},{40,250,170,168},{52,345,253,256},{60,410,292,320}};
    private static final int[][] MAGMA = {{26,230,20},{36,360,35},{46,500,52},{56,650,73}};
    private static final int[][] NOVA = {{12,65,35},{22,120,58},{32,210,134},{42,290,184},{52,375,245}};
    private static final int[][] BOLT = {{1,15,16},{8,30,30},{14,45,53},{20,60,75},{26,85,112},{32,110,153},{38,135,199},{44,160,247},{50,190,303},{56,220,361}};
    private static final int[][] CHAIN = {{32,245,221},{40,360,359},{48,425,441},{56,495,523}};

    private static int[] rank(int[][] rows, int level) {
        int[] best = null;
        for (int[] row : rows) if (row[0] <= level) best = row;
        return best;
    }

    public enum Policy {
        MELEE("Conserve mana", "Keep swinging and spend fully stacked Maelstrom if enabled."),
        SHOCK("Direct damage", "Use Stormstrike when ready, then Earth Shock."),
        DOT("Sustained shocks", "Apply Flame Shock to the kill target. Use Earth Shock between refreshes."),
        TOTEM("Fire totem", "Keep Magma Totem under the enemies, use Fire Nova while it is active, then fill with shocks.");
        public final String title, instruction;
        Policy(String title, String instruction) { this.title=title; this.instruction=instruction; }
    }

    public static final class Result {
        public final Policy policy;
        public String opener = "Melee swing";
        public final List<String> timeline = new ArrayList<>();
        public double firstKill = -1, seconds, damage, mana;
        Result(Policy policy) { this.policy = policy; }
        void cast(int tick, String spell) {
            if (timeline.isEmpty() && tick == 0) opener = spell;
            if (timeline.size() < 8) timeline.add(String.format(Locale.ROOT,"%.1fs %s",tick/2.0,spell));
        }
    }

    public static List<Result> compare(int level, int targets, boolean boss, boolean durable,
            int duration, double meleeDps, double startingMana, double mp5, boolean stormstrike, int maelstromRank) {
        return compare(level, targets, boss, durable, duration, meleeDps, startingMana, mp5, stormstrike, maelstromRank, 0, 0, 0);
    }

    public static List<Result> compare(int level, int targets, boolean boss, boolean durable,
            int duration, double meleeDps, double startingMana, double mp5, boolean stormstrike,
            int maelstromRank, int concussion, int callOfFlame, int reverberation) {
        List<Result> runs = new ArrayList<>();
        for (Policy policy : Policy.values()) {
            if (policy == Policy.TOTEM && rank(MAGMA,level) == null) continue;
            if (policy == Policy.DOT && rank(FLAME,level) == null) continue;
            if (policy == Policy.SHOCK && rank(EARTH, level) == null && !(stormstrike && level >= 25)) continue;
            runs.add(run(policy,level,targets,boss,durable,Math.max(5,meleeDps),
                    Math.max(1,startingMana),Math.max(0,mp5), Math.max(1,Math.min(900,duration)),stormstrike && level>=25,Math.max(0,Math.min(maelstromRank,Math.min(5,level-34))), concussion, callOfFlame, reverberation));
        }
        // Group by a common near-tie window, preserving a transitive comparison.
        double optimum = boss ? runs.stream().mapToDouble(r -> r.damage).max().orElse(0)
                : runs.stream().mapToDouble(r -> r.seconds).min().orElse(0);
        runs.sort((a,b) -> {
            boolean nearA = boss ? a.damage >= optimum*.99 : a.seconds <= optimum+1;
            boolean nearB = boss ? b.damage >= optimum*.99 : b.seconds <= optimum+1;
            if (nearA != nearB) return nearA ? -1 : 1;
            if (nearA && a.mana != b.mana) return Double.compare(b.mana,a.mana);
            return boss ? Double.compare(b.damage,a.damage) : Double.compare(a.seconds,b.seconds);
        });
        return runs;
    }

    private static Result run(Policy policy,int level,int targets,boolean boss,boolean durable,
            double melee,double budget,double mp5,int duration,boolean storm,int maelstrom,int concussion,int callOfFlame,int reverberation) {
        double lightningBonus = 1 + .01 * concussion;
        double fireBonus = 1 + .05 * callOfFlame;
        int dotDuration = 24 + 6 * callOfFlame;
        Result out = new Result(policy);
        int[] earth=rank(EARTH,level), flame=rank(FLAME,level), magma=rank(MAGMA,level),
                nova=rank(NOVA,level), bolt=rank(BOLT,level);
        double mana=budget, stacks=0;
        double[] hp=new double[targets];
        // Synthetic HP is constant across candidate policies and independent of gear.
        Arrays.fill(hp,boss ? 1e9 : level*(durable ? 76.0 : 24.0));
        if (!boss) hp[0] *= .55;
        double initial=Arrays.stream(hp).sum();
        double shock=0;
        int gcd=0, strike=0, novaReady=0, debuffEnd=-1, debuffTarget=-1;
        int fireStart=-100, dotStart=-100, dotTarget=-1;
        int stop=boss ? duration*2 : 7200;
        for (int tick=0;tick<=stop;tick++) {
            int target=0;
            while (target<targets && hp[target]<=0) target++;
            if (target==targets) break;
            out.seconds=tick/2.0;
            if (tick>0 && tick%10==0) mana=Math.min(budget,mana+mp5);
            if (boss && tick==stop) break;
            if (tick%6==0) {
                hp[target]-=3*melee;
                if (maelstrom>0) stacks=Math.min(5,stacks+(5+maelstrom)*3.0/60);
            }
            int age=tick-fireStart;
            if (age>0 && age<=40 && age%4==0 && magma!=null)
                for (int i=0;i<targets;i++) if (hp[i]>0) hp[i]-=magma[2]*fireBonus;
            age=tick-dotStart;
            if (dotTarget>=0 && age>0 && age<=dotDuration && age%6==0 && hp[dotTarget]>0)
                hp[dotTarget]-=flame[3]*fireBonus/4.0;
            while (target<targets && hp[target]<=0) target++;
            if (target<targets && tick>=gcd && (!boss || tick<stop)) {
                String action=null;
                boolean fireActive=tick-fireStart<40;
                double mark=target==debuffTarget && tick<debuffEnd ? 1.2 : 1;
                if (policy==Policy.TOTEM && !fireActive && mana>=magma[1]) {
                    mana-=magma[1]; fireStart=tick; action="Magma Totem";
                } else if (stacks>=5 && bolt!=null) {
                    hp[target]-=bolt[2]*mark*lightningBonus*1.15;
                    stacks=0; debuffEnd=-1; action="Lightning Bolt";
                } else if (policy==Policy.TOTEM && fireActive && tick>=novaReady && mana>=nova[1]) {
                    for (int i=0;i<targets;i++) if (hp[i]>0) hp[i]-=nova[2]*fireBonus;
                    mana-=nova[1]; novaReady=tick+20; action="Fire Nova";
                } else if (policy!=Policy.MELEE && storm && tick>=strike && mana>=stormCost(level)) {
                    mana-=stormCost(level); hp[target]-=3*melee;
                    strike=tick+16; debuffEnd=tick+24; debuffTarget=target; action="Stormstrike";
                } else if (policy!=Policy.MELEE && tick>=shock) {
                    if (policy==Policy.DOT && (dotTarget!=target || tick-dotStart>=dotDuration) && mana>=flame[1]) {
                        mana-=flame[1]; hp[target]-=flame[2]*fireBonus; dotTarget=target; dotStart=tick; action="Flame Shock";
                    } else if (earth!=null && mana>=earth[1]) {
                        mana-=earth[1]; hp[target]-=earth[2]*mark*lightningBonus; debuffEnd=-1; action="Earth Shock";
                    }
                    if (action!=null) shock=tick+12-.4*reverberation;
                }
                if (action!=null) { out.cast(tick,action); gcd=tick+3; }
            }
            if (out.firstKill<0 && Arrays.stream(hp).anyMatch(h -> h<=0)) out.firstKill=tick/2.0;
        }
        out.damage=initial-Arrays.stream(hp).map(h -> Math.max(0,h)).sum();
        out.mana=mana;
        return out;
    }

    // Base mana is absent from Maru's armory snapshot. Explicit scenario estimate.
    private static int stormCost(int level) { return (int)Math.round(.08*(100+24*level)); }
}
