import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { renderRosterUI, isValidMatchResult, resolveHalUrl, loadRoster, transferCaptain } from './main.js';

describe('HATEOAS UI Contract Tests (ua.cdu.edu.fotius.fspm.valorant)', () => {
    beforeEach(() => {
        document.body.innerHTML = `
            <div id="auth-box"></div>
            <div id="user-select"></div>
            <div id="roster-header"></div>
            <div id="agents-grid"></div>
            <div id="hateoas-actions"></div>
        `;
    });

    it('GIVEN Roster response WITH _links.lock_in THEN renders Lock In button in DOM', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: { lock_in: { href: "/api/v1/rosters/r-101/lock", method: "POST" } }
        };
        renderRosterUI(mockRoster);
        const lockBtn = document.getElementById('lock-btn');
        expect(lockBtn).not.toBeNull();
        expect(lockBtn.textContent).toBe('LOCK IN ROSTER');
    });

    it("GIVEN null roster with reason 'unauthenticated' THEN shows Not Logged In prompt and pulses auth-box", () => {
        renderRosterUI(null, 'unauthenticated');
        const header = document.getElementById('roster-header');
        expect(header.textContent).toMatch(/Not Logged In/i);
        const gotoBtn = document.getElementById('goto-login-btn');
        expect(gotoBtn).not.toBeNull();
        expect(document.getElementById('auth-box').className).toMatch(/animate-pulse/);
    });

    it("GIVEN null roster with reason 'error' THEN clears any pulse and shows no login prompt", () => {
        renderRosterUI(null, 'error');
        const header = document.getElementById('roster-header');
        expect(header.innerHTML).toBe('');
        expect(document.getElementById('auth-box').className).not.toMatch(/animate-pulse/);
    });

    it('GIVEN authenticated roster THEN clears auth-box pulse left over from a prior prompt', () => {
        renderRosterUI(null, 'unauthenticated');
        expect(document.getElementById('auth-box').className).toMatch(/animate-pulse/);
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: {}
        };
        renderRosterUI(mockRoster);
        expect(document.getElementById('auth-box').className).not.toMatch(/animate-pulse/);
    });

    it('GIVEN ARCHIVED roster THEN renders UNARCHIVE ROSTER button', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "ARCHIVED", members: [],
            _links: { unarchive: { href: "/api/v1/rosters/r-101/unarchive", method: "POST" } }
        };
        renderRosterUI(mockRoster);
        const unarchiveBtn = Array.from(document.querySelectorAll('button')).find(b => b.textContent === 'UNARCHIVE ROSTER');
        expect(unarchiveBtn).not.toBeNull();
        expect(unarchiveBtn.className).toContain('bg-blue-600');
    });

    it('GIVEN DRAFT roster THEN does NOT render UNARCHIVE ROSTER button', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: {}
        };
        renderRosterUI(mockRoster);
        const unarchiveBtn = Array.from(document.querySelectorAll('button')).find(b => b.textContent === 'UNARCHIVE ROSTER');
        expect(unarchiveBtn).toBeUndefined();
    });

    it('GIVEN empty DRAFT roster (members: []) THEN renders 5 EMPTY slot placeholders', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: { self: { href: "/api/v1/rosters/r-101", method: "GET" } }
        };
        renderRosterUI(mockRoster);
        const grid = document.getElementById('agents-grid');
        expect(grid.innerHTML).toContain('SLOT #1 EMPTY');
        expect(grid.innerHTML).toContain('SLOT #5 EMPTY');
    });

    it('GIVEN roster response with MISSING members field (malformed) THEN does not crash and renders empty slots', () => {
        const malformedRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT",
            _links: { self: { href: "/api/v1/rosters/r-101", method: "GET" } }
        };
        expect(() => renderRosterUI(malformedRoster)).not.toThrow();
        expect(document.getElementById('agents-grid').innerHTML).toContain('SLOT #1 EMPTY');
    });
});

describe('Match submission result validation (no false success card)', () => {
    it('GIVEN a well-formed result THEN it is valid', () => {
        expect(isValidMatchResult({ matchId: 'm-1', deltaRR: 17, tierStatus: 'MAINTAINED' })).toBe(true);
    });

    it('GIVEN negative deltaRR THEN still valid', () => {
        expect(isValidMatchResult({ deltaRR: -12, tierStatus: 'DEMOTE' })).toBe(true);
    });

    it('GIVEN error body (no deltaRR/tierStatus) THEN invalid -> must NOT render green', () => {
        const errorBody = { _embedded: { errors: [{ message: 'Roster must be LOCKED' }] } };
        expect(isValidMatchResult(errorBody)).toBe(false);
    });

    it('GIVEN deltaRR missing or non-numeric THEN invalid', () => {
        expect(isValidMatchResult({ tierStatus: 'MAINTAINED' })).toBe(false);
        expect(isValidMatchResult({ deltaRR: 'not-a-number', tierStatus: 'MAINTAINED' })).toBe(false);
        expect(isValidMatchResult({ deltaRR: NaN, tierStatus: 'MAINTAINED' })).toBe(false);
    });

    it('GIVEN null/undefined body THEN invalid', () => {
        expect(isValidMatchResult(null)).toBe(false);
        expect(isValidMatchResult(undefined)).toBe(false);
        expect(isValidMatchResult({})).toBe(false);
    });
});

describe('resolveHalUrl (follow links, never rebuild routes)', () => {
    it('GIVEN an absolute cross-service href THEN used verbatim (frontend need not know the host)', () => {
        expect(resolveHalUrl('http://analytics.internal/api/v1/matches/submit'))
            .toBe('http://analytics.internal/api/v1/matches/submit');
        expect(resolveHalUrl('https://svc.gcp.example/submit'))
            .toBe('https://svc.gcp.example/submit');
    });

    it('GIVEN a service-relative href THEN prefixed with the roster service base', () => {
        const out = resolveHalUrl('/api/v1/rosters/r-101/lock');
        expect(out.endsWith('/api/v1/rosters/r-101/lock')).toBe(true);
        expect(out).not.toBe('/api/v1/rosters/r-101/lock'); // something was prefixed
    });
});

// lab 2, 1.2: передача капітанства через _links.transfer_captain
describe('Transfer captain (HATEOAS action + Re-GET)', () => {
    const CAPTAIN_LINK = { href: '/api/v1/rosters/r-101/captain', method: 'PUT' };
    const members = [
        { slot: 1, playerId: 'p-001', playerTag: 'ProGamer#EUW', agentKey: 'jett', roleType: 'CAPTAIN' },
        { slot: 2, playerId: 'p-002', playerTag: 'Tactician#UA', agentKey: 'omen', roleType: 'PLAYER' }
    ];
    // ростер очима капітана p-001
    const captainView = {
        id: 'r-101', captainId: 'p-001', mapName: 'Ascent', status: 'DRAFT', members,
        _links: { self: { href: '/api/v1/rosters/r-101', method: 'GET' }, transfer_captain: CAPTAIN_LINK }
    };
    // той самий ростер після передачі: p-001 вже не капітан, посилання немає
    const afterTransferView = {
        id: 'r-101', captainId: 'p-002', mapName: 'Ascent', status: 'DRAFT',
        members: [
            { ...members[0], roleType: 'PLAYER' },
            { ...members[1], roleType: 'CAPTAIN' }
        ],
        _links: { self: { href: '/api/v1/rosters/r-101', method: 'GET' } }
    };

    const jsonResponse = (status, body) => ({
        ok: status >= 200 && status < 300,
        status,
        json: async () => body,
        text: async () => (body === undefined ? '' : JSON.stringify(body))
    });
    const makeCaptainButtons = () => document.querySelectorAll('button[data-transfer-captain]');
    const errorText = () => document.getElementById('match-result-card').textContent;

    let fetchMock;

    // завантажує ростер через loadRoster(), щоб модуль запам'ятав поточний стан
    async function givenLoadedRoster(roster) {
        fetchMock.mockResolvedValueOnce(jsonResponse(200, roster));
        await loadRoster();
        fetchMock.mockClear();
    }

    beforeEach(() => {
        document.body.innerHTML = `
            <div id="auth-box"></div>
            <div id="roster-header"></div>
            <div id="agents-grid"></div>
            <div id="hateoas-actions"></div>
            <div id="match-result-card"></div>
        `;
        localStorage.setItem('jwt_token', 'jwt-token-for-ProGamer#EUW');
        fetchMock = vi.fn();
        vi.stubGlobal('fetch', fetchMock);
    });

    afterEach(() => {
        vi.unstubAllGlobals();
        localStorage.clear();
    });

    it('GIVEN _links.transfer_captain THEN renders Make captain button only for non-captain members', async () => {
        await givenLoadedRoster(captainView);
        const buttons = makeCaptainButtons();
        expect(buttons.length).toBe(1);
        expect(buttons[0].dataset.transferCaptain).toBe('p-002');
    });

    it('GIVEN roster WITHOUT _links.transfer_captain THEN renders no Make captain button', async () => {
        await givenLoadedRoster(afterTransferView);
        expect(makeCaptainButtons().length).toBe(0);
    });

    it('GIVEN 200 OK THEN sends PUT to the link href and re-GETs the roster so buttons follow new _links', async () => {
        await givenLoadedRoster(captainView);
        fetchMock
            .mockResolvedValueOnce(jsonResponse(200))
            .mockResolvedValueOnce(jsonResponse(200, afterTransferView));

        await transferCaptain('p-002');

        expect(fetchMock).toHaveBeenCalledTimes(2);
        const [putUrl, putOptions] = fetchMock.mock.calls[0];
        expect(putUrl.endsWith(CAPTAIN_LINK.href)).toBe(true);
        expect(putOptions.method).toBe('PUT');
        expect(JSON.parse(putOptions.body)).toEqual({ newCaptainId: 'p-002' });
        expect(putOptions.headers['X-Player-Id']).toBe('p-001');
        expect(putOptions.headers['Authorization']).toBe('Bearer jwt-token-for-ProGamer#EUW');

        const [getUrl, getOptions] = fetchMock.mock.calls[1];
        expect(getUrl.endsWith('/api/v1/rosters/r-101')).toBe(true);
        expect(getOptions.method).toBeUndefined(); // GET

        expect(makeCaptainButtons().length).toBe(0);
        expect(errorText().trim()).toBe('');
    });

    it('GIVEN 400 Bad Request THEN shows the ErrorDto message and keeps the roster as is', async () => {
        await givenLoadedRoster(captainView);
        fetchMock.mockResolvedValueOnce(jsonResponse(400, {
            code: 'SELF_CAPTAIN_TRANSFER', message: 'newCaptainId must differ from the current captain ID'
        }));

        await transferCaptain('p-001');

        expect(fetchMock).toHaveBeenCalledTimes(1); // без Re-GET
        expect(errorText()).toMatch(/Captain Transfer Failed/i);
        expect(errorText()).toContain('newCaptainId must differ from the current captain ID');
        expect(makeCaptainButtons().length).toBe(1);
    });

    it('GIVEN 403 Forbidden THEN shows the error and re-GETs the roster (page state was stale)', async () => {
        await givenLoadedRoster(captainView);
        fetchMock
            .mockResolvedValueOnce(jsonResponse(403, {
                code: 'FORBIDDEN_NOT_CAPTAIN', message: 'Only roster captain (p-002) can perform this action'
            }))
            .mockResolvedValueOnce(jsonResponse(200, afterTransferView));

        await transferCaptain('p-002');

        expect(fetchMock).toHaveBeenCalledTimes(2);
        expect(errorText()).toContain('Only roster captain (p-002) can perform this action');
        expect(makeCaptainButtons().length).toBe(0);
    });

    it('GIVEN 409 Conflict THEN shows the error and re-GETs the roster', async () => {
        const lockedView = {
            ...captainView, status: 'LOCKED',
            _links: { self: captainView._links.self, unlock: { href: '/api/v1/rosters/r-101/unlock', method: 'POST' } }
        };
        await givenLoadedRoster(captainView);
        fetchMock
            .mockResolvedValueOnce(jsonResponse(409, {
                code: 'ROSTER_NOT_IN_DRAFT', message: 'Cannot transfer captain when roster status is LOCKED'
            }))
            .mockResolvedValueOnce(jsonResponse(200, lockedView));

        await transferCaptain('p-002');

        expect(fetchMock).toHaveBeenCalledTimes(2);
        expect(errorText()).toContain('Cannot transfer captain when roster status is LOCKED');
        expect(makeCaptainButtons().length).toBe(0);
        expect(document.getElementById('roster-header').textContent).toContain('LOCKED');
    });

    it('GIVEN error response without JSON body THEN shows a default message for the status', async () => {
        await givenLoadedRoster(captainView);
        fetchMock.mockResolvedValueOnce({ ok: false, status: 400, text: async () => 'Bad Request' });

        await transferCaptain('p-002');

        expect(errorText()).toContain('Invalid captain transfer request.');
    });

    it('GIVEN roster without the link WHEN transferCaptain is called THEN no request is sent', async () => {
        await givenLoadedRoster(afterTransferView);

        await transferCaptain('p-001');

        expect(fetchMock).not.toHaveBeenCalled();
        expect(errorText()).toContain('does not offer a captain transfer action');
    });

    it('GIVEN network failure THEN shows the error instead of throwing', async () => {
        await givenLoadedRoster(captainView);
        fetchMock.mockRejectedValueOnce(new Error('Failed to fetch'));

        await expect(transferCaptain('p-002')).resolves.toBeUndefined();
        expect(errorText()).toContain('Failed to fetch');
    });
});
