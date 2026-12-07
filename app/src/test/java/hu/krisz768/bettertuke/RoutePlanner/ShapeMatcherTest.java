package hu.krisz768.bettertuke.RoutePlanner;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ShapeMatcherTest {
    // A loop out and back on the same street, like line 1: east along lat 46.0000 (points 0-100),
    // back west along lat 46.0002 (points 101-201), 0.0001° (~8 m) apart
    private static double[][] OutAndBack() {
        double[][] Shape = new double[202][];
        for (int i = 0; i <= 100; i++) {
            Shape[i] = new double[]{46.0000, 18.000 + i * 0.0001};
        }
        for (int i = 0; i <= 100; i++) {
            Shape[101 + i] = new double[]{46.0002, 18.010 - i * 0.0001};
        }
        return Shape;
    }

    @Test
    public void LoopStopsMatchTheirOwnPass() {
        double[][] Shape = OutAndBack();
        double[][] Stops = {
                {46.0001, 18.000},   // start = end of the loop
                {46.00015, 18.004},  // on the way out, but nearer to the way back
                {46.00005, 18.010},  // turning point (nearer to the end of the way out)
                {46.00005, 18.006},  // on the way back, but nearer to the way out
                {46.0001, 18.000},   // back at the start
        };
        int[] Index = ShapeMatcher.Match(Shape, Stops);
        assertArrayEquals(new int[]{0, 40, 100, 141, 201}, Index);
    }

    @Test
    public void NearestPointAloneWouldPickTheOtherPass() {
        // The reason for the ordered matching: the second stop's nearest point is on the way back
        double[][] Shape = OutAndBack();
        double[] Stop = {46.00015, 18.004};
        int Nearest = 0;
        for (int i = 1; i < Shape.length; i++) {
            if (ShapeMatcher.Distance(Shape[i][0], Shape[i][1], Stop[0], Stop[1]) < ShapeMatcher.Distance(Shape[Nearest][0], Shape[Nearest][1], Stop[0], Stop[1])) {
                Nearest = i;
            }
        }
        assertTrue(Nearest > 100);
    }

    @Test
    public void StopOffTheShapeIsNotAGoodMatch() {
        double[][] Shape = OutAndBack();
        double[][] Stops = {{46.0001, 18.002}, {46.0001, 18.008}, {46.0100, 18.008}};
        int[] Index = ShapeMatcher.Match(Shape, Stops);
        assertTrue(ShapeMatcher.IsGoodMatch(Shape, Index[0], Stops[0]));
        assertTrue(ShapeMatcher.IsGoodMatch(Shape, Index[1], Stops[1]));
        // ~1 km north: the shape doesn't cover it, drawn as a straight line
        assertFalse(ShapeMatcher.IsGoodMatch(Shape, Index[2], Stops[2]));
        for (int k = 1; k < Index.length; k++) {
            assertTrue(Index[k] >= Index[k - 1]);
        }
    }

    @Test
    public void NoShape() {
        assertNull(ShapeMatcher.Match(new double[0][], new double[][]{{46.0, 18.0}}));
    }
}
