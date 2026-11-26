package dev.elfi.gen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

class CityGradeTest {
    @Test
    void segmentInterpolation() {
        HeightSource height = new HeightSource() {
            @Override
            public int groundTopY(int x, int z) {
                return 64 + x;
            }

            @Override
            public int surfaceTopY(int x, int z) {
                return 64 + x;
            }

            @Override
            public int seaLevel() {
                return 63;
            }
        };
        CityGrade grade = new CityGrade(height);
        Macro.Seg seg = Macro.mkSeg(0, 0, 10, 0, 1, 0, 1, 0);
        assertEquals(64, grade.segmentY(seg, 0));
        assertEquals(69, grade.segmentY(seg, 0.5));
        assertEquals(74, grade.segmentY(seg, 1));
    }

    @Test
    void segmentSlopeIsLimitedToOneBlockPerBlock() {
        HeightSource height = new HeightSource() {
            @Override
            public int groundTopY(int x, int z) {
                return x == 0 ? 0 : 20;
            }

            @Override
            public int surfaceTopY(int x, int z) {
                return groundTopY(x, z);
            }

            @Override
            public int seaLevel() {
                return 0;
            }
        };
        CityGrade grade = new CityGrade(height);
        Macro.Seg seg = Macro.mkSeg(0, 0, 10, 0, 1, 0, 1, 0);
        assertEquals(5, grade.segmentY(seg, 0));
        assertEquals(10, grade.segmentY(seg, 0.5));
        assertEquals(15, grade.segmentY(seg, 1));
    }

    @Test
    void segmentSlopeLimitPreservesDirection() {
        HeightSource height = new HeightSource() {
            @Override
            public int groundTopY(int x, int z) {
                return x == 0 ? 20 : 0;
            }

            @Override
            public int surfaceTopY(int x, int z) {
                return groundTopY(x, z);
            }

            @Override
            public int seaLevel() {
                return 0;
            }
        };
        CityGrade grade = new CityGrade(height);
        Macro.Seg seg = Macro.mkSeg(0, 0, 10, 0, 1, 0, 1, 0);
        assertEquals(15, grade.segmentY(seg, 0));
        assertEquals(10, grade.segmentY(seg, 0.5));
        assertEquals(5, grade.segmentY(seg, 1));
    }

    @Test
    void roadHitUsesCoveredThenNearestThenTerrain() {
        HeightSource height = new HeightSource() {
            @Override
            public int groundTopY(int x, int z) {
                return 64 + x;
            }

            @Override
            public int surfaceTopY(int x, int z) {
                return 64 + x;
            }

            @Override
            public int seaLevel() {
                return 63;
            }
        };
        CityGrade grade = new CityGrade(height);
        Macro.Seg seg = Macro.mkSeg(0, 0, 10, 0, 1, 0, 1, 0);
        ReferenceWorld.RoadHit covered = new ReferenceWorld.RoadHit(seg, 0.5, seg, 0.5, null);
        ReferenceWorld.RoadHit near = new ReferenceWorld.RoadHit(null, 0, seg, 1, null);
        ReferenceWorld.RoadHit none = new ReferenceWorld.RoadHit(null, 0, null, 0, null);
        assertEquals(69, grade.roadGrade(covered, 3, 0, false));
        assertEquals(74, grade.roadGrade(near, 3, 0, false));
        assertEquals(67, grade.roadGrade(none, 3, 0, false));
    }

    @Test
    void bridgeRaisesDeckToWaterSurface() {
        HeightSource height = new HeightSource() {
            @Override
            public int groundTopY(int x, int z) {
                return 40;
            }

            @Override
            public int surfaceTopY(int x, int z) {
                return 62;
            }

            @Override
            public int seaLevel() {
                return 30;
            }
        };
        CityGrade grade = new CityGrade(height);
        Macro.Seg seg = Macro.mkSeg(0, 0, 10, 0, 1, 0, 1, 0);
        ReferenceWorld.RoadHit hit = new ReferenceWorld.RoadHit(seg, 0.5, seg, 0.5, null);
        assertEquals(62, grade.roadGrade(hit, 5, 0, true));
        assertEquals(40, grade.roadGrade(hit, 5, 0, false));
    }

    @Test
    void roadHitWorksAroundASettlement() {
        ReferenceWorld world = new ReferenceWorld(0);
        Macro.Sett sett = world.m.settlementsNear(0, 0, 3).get(0);
        for (int dz = -12; dz <= 12; dz += 6) {
            for (int dx = -12; dx <= 12; dx += 6) {
                ReferenceWorld.RoadHit hit = world.roadAt(sett.x + dx, sett.y + dz);
                assertNotNull(hit);
            }
        }
    }

    @Test
    void terrainClampLimitsCutAndFill() {
        HeightSource height = new HeightSource() {
            @Override
            public int groundTopY(int x, int z) {
                return 64;
            }

            @Override
            public int surfaceTopY(int x, int z) {
                return 64;
            }

            @Override
            public int seaLevel() {
                return 63;
            }
        };
        CityGrade grade = new CityGrade(height);
        assertEquals(52, grade.clampToTerrain(30, 0, 0, 12));
        assertEquals(76, grade.clampToTerrain(90, 0, 0, 12));
        assertEquals(64, grade.clampToTerrain(64, 0, 0, 12));
    }
}
