(() => {
  "use strict";

  const tileSize = 128;
  const cellSize = 2;
  const gridSize = tileSize / cellSize;
  const count = gridSize * gridSize;
  const mask = (1n << 64n) - 1n;
  const seed = 6840219234768384318n;
  const increment = -7046029254386353131n;
  const mixOne = -4658895280553007687n;
  const mixTwo = -7723592293110705685n;
  const whiteNoise = new Float32Array(count);
  let state = seed;

  for (let index = 0; index < count; index += 1) {
    state = (state + increment) & mask;
    let value = state;
    value = ((value ^ (value >> 30n)) * mixOne) & mask;
    value = ((value ^ (value >> 27n)) * mixTwo) & mask;
    value ^= value >> 31n;
    const unit = Math.fround(Number((value >> 40n) & 16777215n) / 16777215);
    whiteNoise[index] = Math.fround(Math.fround(unit * 2) - 1);
  }

  const highPass = new Float32Array(count);
  let sumSquares = 0;
  for (let y = 0; y < gridSize; y += 1) {
    const above = ((y - 1 + gridSize) % gridSize) * gridSize;
    const row = y * gridSize;
    const below = ((y + 1) % gridSize) * gridSize;
    for (let x = 0; x < gridSize; x += 1) {
      const left = (x - 1 + gridSize) % gridSize;
      const right = (x + 1) % gridSize;
      let neighbors = whiteNoise[above + left];
      neighbors = Math.fround(neighbors + whiteNoise[above + x]);
      neighbors = Math.fround(neighbors + whiteNoise[above + right]);
      neighbors = Math.fround(neighbors + whiteNoise[row + left]);
      neighbors = Math.fround(neighbors + whiteNoise[row + x]);
      neighbors = Math.fround(neighbors + whiteNoise[row + right]);
      neighbors = Math.fround(neighbors + whiteNoise[below + left]);
      neighbors = Math.fround(neighbors + whiteNoise[below + x]);
      neighbors = Math.fround(neighbors + whiteNoise[below + right]);
      const filtered = Math.fround(whiteNoise[row + x] - Math.fround(neighbors / 9));
      highPass[row + x] = filtered;
      sumSquares += Math.fround(filtered * filtered);
    }
  }

  const scale = Math.max(Math.fround(Math.sqrt(Math.fround(sumSquares / count)) * 2.5), 0.001);
  const pixels = new Uint8ClampedArray(tileSize * tileSize * 4);
  for (let y = 0; y < tileSize; y += 1) {
    const gridY = Math.min(Math.floor(y / cellSize), gridSize - 1);
    for (let x = 0; x < tileSize; x += 1) {
      const gridX = Math.min(Math.floor(x / cellSize), gridSize - 1);
      const normalized = Math.max(-1, Math.min(1, Math.fround(highPass[gridY * gridSize + gridX] / scale)));
      const pixel = (y * tileSize + x) * 4;
      const channel = normalized >= 0 ? 255 : 0;
      pixels[pixel] = channel;
      pixels[pixel + 1] = channel;
      pixels[pixel + 2] = channel;
      pixels[pixel + 3] = Math.round(Math.fround(Math.abs(normalized) * 255));
    }
  }

  const canvas = document.createElement("canvas");
  canvas.width = tileSize;
  canvas.height = tileSize;
  const context = canvas.getContext("2d");
  if (context) {
    context.putImageData(new ImageData(pixels, tileSize, tileSize), 0, 0);
    document.documentElement.style.setProperty("--grain-image", `url("${canvas.toDataURL("image/png")}")`);
  }
})();
