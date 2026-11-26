// Tile catalogue: every (x, y) in the world resolves to exactly one of these.

export const T = {
  DEEP: 0,
  WATER: 1,
  SHALLOW: 2,
  RIVER: 3,
  SAND: 4,
  GRASS: 5,
  MEADOW: 6,
  FOREST: 7,
  UNDERGROWTH: 8,
  ROCK: 9,
  WHEAT: 10,
  CROP: 11,
  SOIL: 12,
  PASTURE: 13,
  HEDGE: 14,
  HIGHWAY: 15,
  HIGHWAY_LINE: 16,
  MEDIAN: 17,
  SHOULDER: 18,
  MAIN_ROAD: 19,
  ROAD_LINE: 20,
  AVENUE: 21,
  STREET: 22,
  LANE: 23,
  PAVEMENT: 24,
  CROSSWALK: 25,
  BRIDGE: 26,
  BRIDGE_RAIL: 27,
  ISLAND: 28,
  PLOT_LAWN: 29,
  PLOT_PAVED: 30,
  PLOT_YARD: 31,
  WALL: 32,
  FLOOR: 33,
  COURTYARD: 34,
  PARK: 35,
  PATH: 36,
  TREE: 37,
  POND: 38,
  PLAZA: 39,
  FOUNTAIN: 40,
  PARKING: 41,
  PARKING_LINE: 42,
  URBAN: 43,
} as const;

export type Group = 'Terrain' | 'Farmland' | 'Roads' | 'Buildings' | 'Civic';

export interface TileInfo {
  id: number;
  name: string;
  rgb: [number, number, number];
  group: Group;
  legend?: boolean;
}

const def = (
  id: number,
  name: string,
  rgb: [number, number, number],
  group: Group,
  legend = true,
): TileInfo => ({ id, name, rgb, group, legend });

export const TILES: TileInfo[] = [
  def(T.DEEP, 'Deep water', [44, 96, 140], 'Terrain'),
  def(T.WATER, 'Water', [58, 118, 162], 'Terrain'),
  def(T.SHALLOW, 'Shallows', [88, 150, 184], 'Terrain'),
  def(T.RIVER, 'River', [70, 134, 178], 'Terrain'),
  def(T.SAND, 'Sand / shore', [216, 202, 154], 'Terrain'),
  def(T.GRASS, 'Grass', [136, 170, 98], 'Terrain'),
  def(T.MEADOW, 'Meadow', [154, 182, 106], 'Terrain'),
  def(T.FOREST, 'Forest canopy', [58, 108, 62], 'Terrain'),
  def(T.UNDERGROWTH, 'Undergrowth', [88, 132, 76], 'Terrain'),
  def(T.ROCK, 'Rock / upland', [152, 148, 138], 'Terrain'),
  def(T.WHEAT, 'Field · wheat', [216, 192, 112], 'Farmland'),
  def(T.CROP, 'Field · green crop', [124, 162, 76], 'Farmland'),
  def(T.SOIL, 'Field · ploughed', [152, 118, 84], 'Farmland'),
  def(T.PASTURE, 'Pasture', [166, 192, 112], 'Farmland'),
  def(T.HEDGE, 'Hedgerow', [68, 102, 56], 'Farmland'),
  def(T.HIGHWAY, 'Highway', [60, 62, 68], 'Roads'),
  def(T.HIGHWAY_LINE, 'Highway lane line', [234, 228, 204], 'Roads'),
  def(T.MEDIAN, 'Highway median', [122, 132, 104], 'Roads'),
  def(T.SHOULDER, 'Road shoulder', [156, 148, 130], 'Roads'),
  def(T.MAIN_ROAD, 'Main road', [78, 80, 86], 'Roads'),
  def(T.ROAD_LINE, 'Centre line', [228, 198, 92], 'Roads'),
  def(T.AVENUE, 'Avenue', [88, 90, 96], 'Roads'),
  def(T.STREET, 'Street', [108, 110, 114], 'Roads'),
  def(T.LANE, 'Country lane', [180, 156, 116], 'Roads'),
  def(T.PAVEMENT, 'Pavement', [198, 194, 186], 'Roads'),
  def(T.CROSSWALK, 'Crosswalk', [232, 230, 224], 'Roads'),
  def(T.BRIDGE, 'Bridge deck', [128, 120, 114], 'Roads'),
  def(T.BRIDGE_RAIL, 'Bridge parapet', [82, 74, 68], 'Roads'),
  def(T.ISLAND, 'Roundabout island', [116, 158, 94], 'Roads'),
  def(T.PLOT_LAWN, 'Plot · garden', [162, 190, 124], 'Buildings'),
  def(T.PLOT_PAVED, 'Plot · paved', [206, 196, 176], 'Buildings'),
  def(T.PLOT_YARD, 'Plot · yard', [174, 168, 158], 'Buildings'),
  def(T.WALL, 'Building wall', [50, 42, 40], 'Buildings'),
  def(T.FLOOR, 'Building floor', [198, 124, 96], 'Buildings'),
  def(T.COURTYARD, 'Courtyard', [180, 188, 150], 'Buildings'),
  def(T.PARK, 'Park lawn', [120, 176, 100], 'Civic'),
  def(T.PATH, 'Footpath', [216, 198, 162], 'Civic'),
  def(T.TREE, 'Tree', [50, 118, 62], 'Civic'),
  def(T.POND, 'Pond', [84, 150, 192], 'Civic'),
  def(T.PLAZA, 'Plaza', [214, 202, 182], 'Civic'),
  def(T.FOUNTAIN, 'Fountain', [112, 182, 216], 'Civic'),
  def(T.PARKING, 'Car park', [120, 122, 126], 'Civic'),
  def(T.PARKING_LINE, 'Parking bay line', [204, 204, 204], 'Civic'),
  def(T.URBAN, 'Built-up (overview)', [188, 150, 128], 'Buildings', false),
];

/** Floor tints indexed by variant. 0-5 civic/residential, 6-7 industrial. */
const FLOORS: [number, number, number][] = [
  [198, 124, 96],
  [212, 156, 108],
  [182, 106, 90],
  [134, 142, 158],
  [224, 208, 180],
  [164, 90, 78],
  [152, 164, 176],
  [180, 186, 192],
];

const SHADE = [0, -0.045, 0.04, -0.02, 0.025, -0.07, 0.06, 0.01];

/** Packed little-endian ABGR colours, indexed by tile * 8 + variant. */
export const LUT = new Uint32Array(TILES.length * 8);
export const LUT_RGB: [number, number, number][] = [];

for (const t of TILES) {
  for (let v = 0; v < 8; v++) {
    let [r, g, b] = t.rgb;
    if (t.id === T.FLOOR) {
      [r, g, b] = FLOORS[v];
    } else if (t.id === T.MAIN_ROAD && v === 7) {
      [r, g, b] = [124, 120, 108]; // country-scale overview: minor roads recede
    } else if (t.id === T.CROSSWALK && v === 1) {
      [r, g, b] = TILES[T.STREET].rgb;
    } else if (t.id !== T.WALL) {
      const k = 1 + SHADE[v];
      r = Math.max(0, Math.min(255, Math.round(r * k)));
      g = Math.max(0, Math.min(255, Math.round(g * k)));
      b = Math.max(0, Math.min(255, Math.round(b * k)));
    }
    LUT[t.id * 8 + v] = (255 << 24) | (b << 16) | (g << 8) | r;
    LUT_RGB[t.id * 8 + v] = [r, g, b];
  }
}

export const css = (rgb: [number, number, number]) => `rgb(${rgb[0]},${rgb[1]},${rgb[2]})`;
