package EmployeeManagementSystem.faceattendance;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Arrays;

/** One encrypted face pattern per employee. Face punch is required only after HR approves it. */
@Entity
@Table(name = "face_enrollments", uniqueConstraints = @UniqueConstraint(
        name = "uq_face_enrollments_employee", columnNames = "employee_id"))
public class FaceEnrollment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "employee_id", nullable = false, updatable = false)
    private Long employeeId;

    @Lob
    @Column(name = "encrypted_template", nullable = false, columnDefinition = "LONGBLOB")
    private byte[] encryptedTemplate;

    @Column(name = "model_sha256", nullable = false, length = 64)
    private String modelSha256;

    @Column(name = "policy_version", nullable = false, length = 80)
    private String policyVersion;

    @Column(name = "enrolled_at", nullable = false)
    private Instant enrolledAt;

    /** HR or Admin user who confirmed this face belongs to the employee; null while waiting. */
    @Column(name = "approved_by", length = 80)
    private String approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Version
    private Long revision;

    protected FaceEnrollment() {}

    public FaceEnrollment(long employeeId, byte[] encryptedTemplate,
                          String modelSha256, String policyVersion, Instant enrolledAt) {
        this.employeeId = employeeId;
        setEncryptedTemplate(encryptedTemplate);
        this.modelSha256 = modelSha256;
        this.policyVersion = policyVersion;
        this.enrolledAt = enrolledAt;
    }

    public Long getId() { return id; }
    public Long getEmployeeId() { return employeeId; }
    public byte[] getEncryptedTemplate() {
        return encryptedTemplate == null ? null : Arrays.copyOf(encryptedTemplate, encryptedTemplate.length);
    }
    protected void setEncryptedTemplate(byte[] encryptedTemplate) {
        this.encryptedTemplate = encryptedTemplate == null ? null :
                Arrays.copyOf(encryptedTemplate, encryptedTemplate.length);
    }
    public String getModelSha256() { return modelSha256; }
    public String getPolicyVersion() { return policyVersion; }
    public Instant getEnrolledAt() { return enrolledAt; }
    public Long getRevision() { return revision; }
    public String getApprovedBy() { return approvedBy; }
    public Instant getApprovedAt() { return approvedAt; }
    public boolean isApproved() { return approvedAt != null; }

    public void approve(String approver, Instant when) {
        if (approver == null || approver.isBlank() || approver.length() > 80) throw new IllegalArgumentException("INVALID_APPROVER");
        this.approvedBy = approver;
        this.approvedAt = when;
    }
}
