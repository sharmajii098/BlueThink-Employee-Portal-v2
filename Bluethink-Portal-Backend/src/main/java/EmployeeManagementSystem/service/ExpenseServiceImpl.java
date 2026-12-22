package EmployeeManagementSystem.service;
import EmployeeManagementSystem.entity.ExpenseClaim;
import EmployeeManagementSystem.repository.ExpenseClaimRepository;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime; import java.util.*;
@Service
public class ExpenseServiceImpl implements ExpenseService {
 private final ExpenseClaimRepository repo; public ExpenseServiceImpl(ExpenseClaimRepository r){repo=r;}
 public List<ExpenseClaim> my(String u){return repo.findByUserIdOrderByExpenseDateDesc(u);} public List<ExpenseClaim> all(){return repo.findAllByOrderByExpenseDateDesc();}
 public ExpenseClaim create(ExpenseClaim e,String u,String n){validate(e);e.setId(null);e.setUserId(u);e.setEmployeeName(n);e.setStatus("PENDING");return repo.save(e);}
 public ExpenseClaim update(Long id,ExpenseClaim x,String u){ExpenseClaim e=get(id);if(!e.getUserId().equals(u)||!("PENDING".equals(e.getStatus())||"REJECTED".equals(e.getStatus())))throw new IllegalArgumentException("Only your pending or rejected claims can be edited."); validate(x);e.setCategory(x.getCategory());e.setAmount(x.getAmount());e.setExpenseDate(x.getExpenseDate());e.setDescription(x.getDescription());e.setReceiptName(x.getReceiptName());return repo.save(e);}
 public ExpenseClaim review(Long id,String status,String comment,String reviewer){if(!Set.of("APPROVED","REJECTED","PAID").contains(status))throw new IllegalArgumentException("Invalid expense status.");ExpenseClaim e=get(id);if(!"PENDING".equals(e.getStatus())&&!("APPROVED".equals(e.getStatus())&&"PAID".equals(status)))throw new IllegalArgumentException("Only pending claims can be reviewed, and approved claims can be marked paid.");e.setStatus(status);e.setApproverComment(comment);e.setApprovedBy(reviewer);e.setReviewedAt(LocalDateTime.now());return repo.save(e);}
 public void delete(Long id,String u){ExpenseClaim e=get(id);if(!e.getUserId().equals(u)||!"PENDING".equals(e.getStatus()))throw new IllegalArgumentException("Only your pending claims can be deleted.");repo.delete(e);} public ExpenseClaim get(Long id){return repo.findById(id).orElseThrow(()->new NoSuchElementException("Expense claim not found."));}
 static final double MAX_AMOUNT = 1_000_000;
 /** A claim needs a category, an amount above zero and an expense date that is not in the future. */
 static void validate(ExpenseClaim e){
  if(e==null)throw new IllegalArgumentException("Expense details are required.");
  if(e.getCategory()==null||e.getCategory().isBlank())throw new IllegalArgumentException("Choose an expense category.");
  Double amount=e.getAmount();
  if(amount==null||!Double.isFinite(amount)||amount<=0)throw new IllegalArgumentException("Amount must be greater than zero.");
  if(amount>MAX_AMOUNT)throw new IllegalArgumentException("Amount is too large. Contact HR for claims over 10,00,000.");
  e.setAmount(Math.round(amount*100)/100.0);
  if(e.getExpenseDate()==null)throw new IllegalArgumentException("Expense date is required.");
  if(e.getExpenseDate().isAfter(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"))))throw new IllegalArgumentException("Expense date cannot be in the future.");
 }
}