import { parseClientMessage } from '../../src/signaling/messages';

describe('parseClientMessage', () => {
  it('parses a valid auth message', () => {
    const raw = JSON.stringify({ type: 'auth', deviceId: 'd1', token: 't1' });
    expect(parseClientMessage(raw)).toEqual({ type: 'auth', deviceId: 'd1', token: 't1' });
  });

  it('parses a call message', () => {
    const raw = JSON.stringify({ type: 'call', to: 'd2' });
    expect(parseClientMessage(raw)).toEqual({ type: 'call', to: 'd2' });
  });

  it('parses an offer with sdp', () => {
    const raw = JSON.stringify({ type: 'offer', to: 'd2', sdp: 'v=0...' });
    expect(parseClientMessage(raw)).toEqual({ type: 'offer', to: 'd2', sdp: 'v=0...' });
  });

  it('parses an ice candidate', () => {
    const cand = { candidate: 'a', sdpMid: '0' };
    const raw = JSON.stringify({ type: 'ice', to: 'd2', candidate: cand });
    expect(parseClientMessage(raw)).toEqual({ type: 'ice', to: 'd2', candidate: cand });
  });

  it('returns null for invalid JSON', () => {
    expect(parseClientMessage('not json')).toBeNull();
  });

  it('returns null for unknown type', () => {
    expect(parseClientMessage(JSON.stringify({ type: 'nope' }))).toBeNull();
  });

  it('returns null when required field missing', () => {
    expect(parseClientMessage(JSON.stringify({ type: 'auth', deviceId: 'd1' }))).toBeNull();
    expect(parseClientMessage(JSON.stringify({ type: 'call' }))).toBeNull();
    expect(parseClientMessage(JSON.stringify({ type: 'offer', to: 'd2' }))).toBeNull();
  });
});
