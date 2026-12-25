// Version calculation only. This deliberately cannot publish, create tags, or run prepare hooks.
import semanticRelease from 'semantic-release';
import { execFileSync } from 'node:child_process';
import { mkdir, writeFile, appendFile } from 'node:fs/promises';

const sha = process.env.GITHUB_SHA;
const branch = process.env.GITHUB_REF_NAME;
const repo = 'MtndaleRedneck/MtndalePatches';
if (!/^[a-f0-9]{40}$/.test(sha || '') || !['main', 'dev'].includes(branch)
    || process.env.GITHUB_REPOSITORY !== repo || !process.env.GITHUB_OUTPUT) {
  throw new Error('Missing reviewed release context.');
}
// GitHub generates the tag only when the draft is published. It does not write
// semantic-release channel notes. Reconstruct its dev-channel notes in this
// runner checkout so the planner recognizes previous dev tags. Never push notes.
if (branch === 'dev') {
  const git = (...args) => execFileSync('git', args, {encoding:'utf8', stdio:['ignore','pipe','pipe']}).trim();
  const tags = git('for-each-ref', '--merged', sha, '--format=%(refname:short)', 'refs/tags').split('\n');
  for (const tag of tags.filter(v => /^v\d+\.\d+\.\d+-dev\.[1-9]\d*$/.test(v))) {
    const ref = `semantic-release-${tag}`;
    const name = `refs/notes/${ref}`;
    const found = git('for-each-ref', '--format=%(refname)', name);
    if (found) {
      const note = JSON.parse(git('notes', '--ref', ref, 'show', tag));
      if (!Array.isArray(note.channels) || !note.channels.includes('dev')) {
        throw new Error('Existing semantic-release note does not identify the dev channel.');
      }
    } else {
      git('-c','user.name=github-actions[bot]','-c','user.email=41898282+github-actions[bot]@users.noreply.github.com',
          'notes','--ref',ref,'add','-m','{"channels":["dev"]}',tag);
    }
  }
}
const result = await semanticRelease({ dryRun: true });
if (!result?.nextRelease) {
  await appendFile(process.env.GITHUB_OUTPUT, 'has_release=false\n');
} else {
  const {version, gitTag, gitHead, notes} = result.nextRelease;
  const versionPattern = branch === 'dev'
    ? /^\d+\.\d+\.\d+-dev\.[1-9]\d*$/ : /^\d+\.\d+\.\d+$/;
  if (gitHead !== sha || gitTag !== `v${version}` || !versionPattern.test(version) || typeof notes !== 'string') {
    throw new Error('Release plan differs from the reviewed commit or channel.');
  }
  await mkdir('patches/build/release-upload', {recursive:true});
  await writeFile('patches/build/release-upload/notes.md', `${notes.trim()}\n`);
  await appendFile(process.env.GITHUB_OUTPUT, `has_release=true\nversion=${version}\n`);
}
