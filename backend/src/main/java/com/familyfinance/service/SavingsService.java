package com.familyfinance.service;

import com.familyfinance.common.BusinessException;
import com.familyfinance.domain.entity.Account;
import com.familyfinance.domain.entity.Transaction;
import com.familyfinance.domain.enumtype.AccountType;
import com.familyfinance.domain.enumtype.OwnerType;
import com.familyfinance.domain.enumtype.TransactionSource;
import com.familyfinance.domain.enumtype.TransactionType;
import com.familyfinance.dto.SettleSavingsRequest;
import com.familyfinance.dto.SettleSavingsResultDTO;
import com.familyfinance.repository.AccountRepo;
import com.familyfinance.security.FamilyContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

/**
 * Tất toán sổ tiết kiệm (007 FR-019a, research R9): trong MỘT transaction ghi thu tiền lãi vào sổ, chuyển
 * toàn bộ số dư sang tài khoản nhận, rồi đóng sổ. Cả hai bút toán đi qua TransactionService
 * (sp_save_transaction); lỗi ở bất kỳ bước nào thì không ghi gì.
 */
@Service
@RequiredArgsConstructor
public class SavingsService {

    private final AccountService accountService;
    private final AccountRepo accountRepo;
    private final TransactionService transactionService;
    private final FamilyContext familyContext;
    private final Clock clock;

    /** Tất toán sổ tiết kiệm: ghi lãi, chuyển tiền sang tài khoản nhận. */
    @Transactional
    public SettleSavingsResultDTO settle(UUID accountId, SettleSavingsRequest req) {
        UUID familyId = familyContext.getCurrentFamilyId();
        Account savings = accountService.require(familyId, accountId);
        if (savings.getType() != AccountType.SAVINGS) {
            throw new BusinessException("ACCOUNT_NOT_SAVINGS", "Chỉ tất toán được tài khoản tiết kiệm");
        }
        if (accountId.equals(req.getTargetAccountId())) {
            throw new BusinessException("SAME_ACCOUNT", "Tài khoản nhận phải khác sổ tiết kiệm");
        }
        Account target = accountService.require(familyId, req.getTargetAccountId());
        if (target.getClosedAt() != null) {
            throw new BusinessException("ACCOUNT_CLOSED", "Tài khoản nhận \"" + target.getName() + "\" đã đóng");
        }

        String interestKey = req.getRequestId() + ":interest";
        String transferKey = req.getRequestId() + ":transfer";
        SettleSavingsResultDTO result = new SettleSavingsResultDTO();

        if (savings.getClosedAt() != null) {
            // Gửi lại yêu cầu đã tất toán xong: trả kết quả hiện có.
            if (transactionService.alreadyRecorded(familyId, transferKey)
                    || transactionService.alreadyRecorded(familyId, interestKey)) {
                result.setAccount(accountService.toResponse(familyId, savings));
                return result;
            }
            throw new BusinessException("ACCOUNT_CLOSED", "Sổ \"" + savings.getName() + "\" đã đóng");
        }
        accountService.assertNoOpenFundsOrUse(savings);

        LocalDate date = req.getDate() != null ? req.getDate() : LocalDate.now(clock);
        String month = YearMonth.from(date).toString();

        if (req.getInterest() != null && req.getInterest() > 0) {
            Transaction income = base(TransactionType.INCOME, req.getInterest(), date, month,
                    "Lãi tất toán sổ " + savings.getName());
            income.setAccountTo(savings.getId());
            result.setInterestTransactionId(transactionService.execute(income, interestKey, null).getId());
        }

        long balance = accountRepo.ledgerBalance(savings.getId());
        if (balance > 0) {
            Transaction transfer = base(TransactionType.TRANSFER, balance, date, month,
                    "Tất toán sổ " + savings.getName());
            transfer.setAccountFrom(savings.getId());
            transfer.setAccountTo(target.getId());
            result.setTransferTransactionId(transactionService.execute(transfer, transferKey, null).getId());
        }

        Account fresh = accountService.require(familyId, accountId);
        accountService.assertClosable(fresh);
        accountService.markClosed(fresh);
        result.setAccount(accountService.toResponse(familyId, accountService.require(familyId, accountId)));
        return result;
    }

    /** Giao dịch với các trường chung của việc tất toán. */
    private static Transaction base(TransactionType type, long amount, LocalDate date, String month, String note) {
        Transaction tx = new Transaction();
        tx.setType(type);
        tx.setAmount(amount);
        tx.setDate(date);
        tx.setClosingMonth(month);
        tx.setOwnerType(OwnerType.FAMILY);
        tx.setSource(TransactionSource.MANUAL);
        tx.setNote(note);
        return tx;
    }
}
