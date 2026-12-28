package org.catrobat.catroid.editor;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GridSnapTest {
    @Test
    public void enablingAndDisablingKeepsTheLastStep() {
        GridSnap grid = new GridSnap();
        assertFalse(grid.enabled);
        assertEquals("1", grid.stepText());
        assertTrue(grid.apply("0,25"));
        assertTrue(grid.enabled);
        assertEquals(1.25f, grid.snap(1.31f), 0f);
        assertEquals(-1.5f, grid.snap(-1.4f), 0f);
        grid.enabled = false;
        assertEquals("0.25", grid.stepText());
        assertTrue(grid.apply("0.5"));
        assertEquals(1.5f, grid.snap(1.31f), 0f);
        assertTrue(grid.apply("0,1"));
        assertEquals("0.1", grid.stepText());
        assertTrue(grid.apply("0.0005"));
        assertEquals("0.0005", grid.stepText());
    }

    @Test
    public void invalidInputDoesNotChangeSettings() {
        GridSnap grid = new GridSnap();
        for (String input : new String[]{"", "-1", "0", "1,2.3", "NaN", "Infinity", "1e50"}) {
            assertFalse(input, grid.apply(input));
        }
        assertFalse(grid.enabled);
        assertEquals("1", grid.stepText());
    }
}
