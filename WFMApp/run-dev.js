const { spawn } = require('child_process');
const path = require('path');

const projectDir = __dirname;
console.log('Starting from directory:', projectDir);

const nextPath = path.join(projectDir, 'node_modules', 'next', 'dist', 'bin', 'next');
console.log('Next.js path:', nextPath);

const child = spawn('node', [nextPath, 'dev'], {
  cwd: projectDir,
  stdio: 'inherit',
  env: { ...process.env, PWD: projectDir }
});

child.on('error', (err) => {
  console.error('Failed to start Next.js:', err);
});

child.on('close', (code) => {
  console.log(`Next.js process exited with code ${code}`);
});
