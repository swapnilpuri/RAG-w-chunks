import { SCREEN_GROUPS, SCREENS } from './screens';
import { routes } from '../app.routes';

describe('Studio screens (wireframes v1.0, ADR-0010 §1-§2)', () => {
  it('lists the 28 screens once, in the prototype\'s 8 groups and order', () => {
    expect(SCREEN_GROUPS.map(g => g.name)).toEqual(['Home & Access', 'Knowledge Studio', 'Indexing & Retrieval',
      'Graph Studio', 'RAG Studio', 'Evaluation Studio', 'Models & Operations', 'Administration']);
    expect(SCREENS.length).toBe(28);
    expect(new Set(SCREENS.map(s => s.id)).size).toBe(28);
    expect(SCREEN_GROUPS.map(g => g.screens.map(s => Number(s.id.slice(3))))).toEqual([[1, 2], [3, 4, 5, 6], [7, 8, 12],
      [9, 10, 11], [13, 14, 15], [16, 17, 18, 19, 20, 21, 22], [23, 24, 25, 26, 27], [28]]);
  });

  it('implements exactly the M3.1 and M3.2 screens, each with a /wf-0NN-<slug> route', () => {
    const implemented = SCREENS.filter(s => s.route);
    expect(implemented.map(s => s.id)).toEqual(['WF-001', 'WF-012', 'WF-014', 'WF-015', 'WF-023', 'WF-025', 'WF-026', 'WF-028']);
    expect(implemented.every(s => s.milestone === 'M3.1' || s.milestone === 'M3.2')).toBeTrue();
    const paths = routes.map(r => r.path);
    for (const s of implemented) {
      expect(s.route).toMatch(new RegExp(`^${s.id.toLowerCase()}-[a-z]+$`));
      expect(paths).toContain(s.route as string);
    }
    expect(paths).toContain('');
    expect(paths).toContain('wf-015-evidence/:traceId');
  });

  it('gives every not-yet-implemented screen its register milestone and no route', () => {
    const later = SCREENS.filter(s => !s.route);
    expect(later.length).toBe(20);
    expect(later.every(s => /^M\d+(\.\d)?$/.test(s.milestone) && s.milestone !== 'M3.1')).toBeTrue();
  });
});
