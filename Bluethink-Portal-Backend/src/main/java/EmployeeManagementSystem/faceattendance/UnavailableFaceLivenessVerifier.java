package EmployeeManagementSystem.faceattendance;

/** Never accepts liveness evidence. This is the ONLY supplied liveness implementation. */
public final class UnavailableFaceLivenessVerifier implements FaceLivenessVerifier {
    @Override
    public boolean verifyForChallenge(long employeeId, FacePunchAction action,
                                      String challengeToken, byte[] cameraFrame) {
        return false;
    }
}