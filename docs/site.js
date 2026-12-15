const scenes = [
  ['ridge', 'today', 'A strong start'],
  ['tide', 'wave', 'Keep a steady pace'],
  ['forest', 'forest', 'A lighter day'],
  ['ember', 'cloud', 'Time to ease off']
];
let selected = 0;
const day = document.querySelector('#day');
const scene = document.querySelector('.scene');
function showScene(delta) {
  selected = (selected + delta + scenes.length) % scenes.length;
  const [landscape, shot, title] = scenes[selected];
  scene.src = 'assets/' + (landscape === 'forest' ? 'mist' : landscape) + '.webp';
  day.src = 'assets/' + shot + '.webp';
  day.alt = 'Today on Android. ' + title + '. Sample readings.';
  document.querySelector('#sceneLabel').textContent = title;
  scene.classList.remove('changed');
  void scene.offsetWidth;
  scene.classList.add('changed');
}
document.querySelector('#prev').onclick = () => showScene(-1);
document.querySelector('#next').onclick = () => showScene(1);
const stories = document.querySelectorAll('.stories details');
const screen = document.querySelector('#screen');
stories.forEach(story => story.addEventListener('toggle', () => {
  if (!story.open) return;
  stories.forEach(other => { if (other !== story) other.open = false; });
  screen.src = 'assets/' + story.dataset.img + '.webp';
  screen.alt = story.dataset.alt;
}));
