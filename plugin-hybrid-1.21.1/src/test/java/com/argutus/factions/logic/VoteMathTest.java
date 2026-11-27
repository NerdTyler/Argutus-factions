package com.argutus.factions.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoteMathTest {

    @Test
    void majorityOfCastPasses() {
        assertTrue(VoteMath.outcome(3, 2));
        assertTrue(VoteMath.outcome(1, 0));
    }

    @Test
    void tieFails() {
        assertFalse(VoteMath.outcome(2, 2));
    }

    @Test
    void minorityFails() {
        assertFalse(VoteMath.outcome(1, 3));
    }

    @Test
    void noBallotsFails() {
        assertFalse(VoteMath.outcome(0, 0));
    }

    @Test
    void allVotedDetection() {
        assertTrue(VoteMath.allVoted(5, 5));
        assertTrue(VoteMath.allVoted(6, 5));
        assertFalse(VoteMath.allVoted(4, 5));
        assertFalse(VoteMath.allVoted(0, 0));
    }

    @Test
    void supermajorityThreeOfFourPassesAtSeventyFivePercent() {
        assertTrue(VoteMath.passedSupermajority(3, 1, 0.75));
    }

    @Test
    void supermajorityTwoOfThreeFailsAtSeventyFivePercent() {
        // 2/3 = 0.667 < 0.75
        assertFalse(VoteMath.passedSupermajority(2, 1, 0.75));
    }

    @Test
    void supermajorityNoBallotsFails() {
        assertFalse(VoteMath.passedSupermajority(0, 0, 0.75));
        assertFalse(VoteMath.passedSupermajority(0, 0, 0.0));
    }

    @Test
    void supermajorityExactThresholdAndUnanimousPass() {
        assertTrue(VoteMath.passedSupermajority(3, 0, 0.75));
        assertTrue(VoteMath.passedSupermajority(1, 1, 0.50));
        assertFalse(VoteMath.passedSupermajority(1, 2, 0.50));
    }
}
