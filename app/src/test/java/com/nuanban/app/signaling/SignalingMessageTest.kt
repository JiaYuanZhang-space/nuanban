package com.nuanban.app.signaling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalingMessageTest {

    @Test fun encodes_auth() {
        val json = encodeOutgoing(Outgoing.Auth("d1", "t1"))
        assertEquals("""{"type":"auth","deviceId":"d1","token":"t1"}""", json)
    }

    @Test fun encodes_call() {
        assertEquals("""{"type":"call","to":"d2"}""", encodeOutgoing(Outgoing.Call("d2")))
    }

    @Test fun encodes_accept_reject_hangup() {
        assertEquals("""{"type":"accept","to":"d2"}""", encodeOutgoing(Outgoing.Accept("d2")))
        assertEquals("""{"type":"reject","to":"d2"}""", encodeOutgoing(Outgoing.Reject("d2")))
        assertEquals("""{"type":"hangup","to":"d2"}""", encodeOutgoing(Outgoing.Hangup("d2")))
    }

    @Test fun parses_auth_ok() {
        assertEquals(Incoming.AuthOk, parseIncoming("""{"type":"auth-ok"}"""))
    }

    @Test fun parses_auth_fail() {
        assertEquals(Incoming.AuthFail("bad token"), parseIncoming("""{"type":"auth-fail","reason":"bad token"}"""))
    }

    @Test fun parses_incoming_call() {
        assertEquals(Incoming.IncomingCall("d9"), parseIncoming("""{"type":"incoming-call","from":"d9"}"""))
    }

    @Test fun parses_accepted_rejected_hangup() {
        assertEquals(Incoming.Accepted("a"), parseIncoming("""{"type":"accepted","from":"a"}"""))
        assertEquals(Incoming.Rejected("a"), parseIncoming("""{"type":"rejected","from":"a"}"""))
        assertEquals(Incoming.Hangup("a"), parseIncoming("""{"type":"hangup","from":"a"}"""))
    }

    @Test fun parses_peer_offline_and_error() {
        assertEquals(Incoming.PeerOffline("x"), parseIncoming("""{"type":"peer-offline","to":"x"}"""))
        assertEquals(Incoming.Err("nope"), parseIncoming("""{"type":"error","reason":"nope"}"""))
    }

    @Test fun parses_offer_answer_ice() {
        assertEquals(Incoming.Offer("a", "SDP"), parseIncoming("""{"type":"offer","from":"a","sdp":"SDP"}"""))
        assertEquals(Incoming.Answer("a", "SDP"), parseIncoming("""{"type":"answer","from":"a","sdp":"SDP"}"""))
        val ice = parseIncoming("""{"type":"ice","from":"a","candidate":{"x":1}}""")
        assertTrue(ice is Incoming.Ice && (ice as Incoming.Ice).from == "a")
    }

    @Test fun returns_null_for_garbage() {
        assertEquals(null, parseIncoming("not json"))
        assertEquals(null, parseIncoming("""{"type":"weird"}"""))
    }
}
