package EmployeeManagementSystem.faceattendance;

/**
 * Server-side presentation-attack/liveness policy contract, not a client flag.
 * Future implementation MUST validate fresh challenge-bound multi-frame evidence,
 * reject screens/prints/replays, and be independently evaluated on target cameras.
 * A single JPEG is NOT proof of liveness. No real implementation is supplied here.
 */
public interface FaceLivenessVerifier {
    boolean verifyForChallenge(long employeeId, FacePunchAction action,
                               String challengeToken, byte[] cameraFrame);
}