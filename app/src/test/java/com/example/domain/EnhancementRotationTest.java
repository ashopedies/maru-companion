package com.example.domain;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class EnhancementRotationTest {
    @Test public void noAdvancedSpellsBeforeTrainerLevel() {
        List<EnhancementRotation.Result> runs = EnhancementRotation.compare(3,1,false,false,120,15,300,0,true,5);
        assertEquals(1,runs.size());
        assertTrue(runs.get(0).timeline.isEmpty());
    }

    @Test public void eachEncounterProducesBoundedResults() {
        for (int count : new int[]{1,2,3,5}) {
            for (boolean boss : new boolean[]{false,true}) {
                List<EnhancementRotation.Result> runs = EnhancementRotation.compare(51,count,boss,true,120,75,3600,8,true,5);
                assertEquals(4,runs.size());
                for (EnhancementRotation.Result r : runs) {
                    assertTrue(r.mana>=0 && r.mana<=3600);
                    assertTrue(r.damage>0);
                    if (boss) assertEquals(120,r.seconds,0);
                    else assertTrue(r.firstKill>=0 && r.firstKill<=r.seconds);
                }
            }
        }
    }
}
