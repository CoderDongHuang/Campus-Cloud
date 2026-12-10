package com.sharecampus.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.order.OrderIdGenerator;
import com.sharecampus.order.dto.PurchaseReconciliation;
import com.sharecampus.order.dto.SupplierReconciliationSummary;
import com.sharecampus.order.dto.SupplierPerformanceSummary;
import com.sharecampus.order.dto.QuoteComparison;
import com.sharecampus.order.entity.*;
import com.sharecampus.order.mapper.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Service
@RequiredArgsConstructor
public class MaintenanceProcurementService {
    private final MaintenanceSupplierMapper suppliers;
    private final MaintenanceContractMapper contracts;
    private final MaintenancePurchaseMapper purchases;
    private final MaintenancePurchaseItemMapper items;
    private final MaintenancePurchasePaymentMapper payments;
    private final MaintenanceQuoteMapper quotes;
    private final MaintenancePurchaseReceiptMapper receipts;
    private final MaintenancePurchaseReceiptLineMapper receiptLines;
    private final MaintenanceMaterialMapper materials;
    private final MaintenanceService maintenance;
    private final OrderIdGenerator ids;

    public record SupplierInput(String supplierCode, String name, String contactName, String contactPhone,
                                String serviceScope, String status) {}
    public record PurchaseLine(Long materialId, Integer quantity, BigDecimal unitPrice, Long quoteId) {
        public PurchaseLine(Long materialId, Integer quantity, BigDecimal unitPrice) { this(materialId, quantity, unitPrice, null); }
    }
    public record PurchaseInput(String requestId, Long supplierId, String note, List<PurchaseLine> lines,
                                Long contractId, LocalDate expectedDeliveryOn) {
        public PurchaseInput(String requestId, Long supplierId, String note, List<PurchaseLine> lines) {
            this(requestId, supplierId, note, lines, null, null);
        }
        public PurchaseInput(String requestId, Long supplierId, String note, List<PurchaseLine> lines, Long contractId) {
            this(requestId, supplierId, note, lines, contractId, null);
        }
    }
    public record PurchaseDetail(MaintenancePurchase purchase, List<MaintenancePurchaseItem> items,
                                 List<MaintenancePurchasePayment> payments, BigDecimal remainingAmount,
                                 List<MaintenancePurchaseReceipt> receipts, List<MaintenancePurchaseReceiptLine> receiptLines) {}
    public record ReceiptLine(Long itemId, Integer acceptedQuantity, Integer rejectedQuantity) {}
    public record ReceiptInput(String requestId, String note, List<ReceiptLine> lines) {}
    public record QuoteInput(Long supplierId, Long materialId, String quoteNo, BigDecimal unitPrice,
                             Integer minQuantity, Integer leadDays, LocalDate validFrom, LocalDate validUntil, String note) {}
    public record PaymentInput(String requestId, BigDecimal amount, String paymentReference, String note) {}
    public record SupplierReconciliation(MaintenanceSupplier supplier, LocalDate asOfDate,
                                         SupplierReconciliationSummary summary, Page<PurchaseReconciliation> purchases) {}
    public record SupplierPerformance(MaintenanceSupplier supplier, LocalDate asOfDate, SupplierPerformanceSummary summary) {}
    public record ContractInput(Long supplierId, String contractNo, String title, LocalDate startsOn,
                                LocalDate endsOn, Integer paymentDays, String terms, String status) {}

    public Page<MaintenanceContract> contracts(Long supplierId, int page) {
        AccessGuard.requireRole("ADMIN");
        if (page < 1 || page > 10000) throw new BizException(ErrorCode.PARAM_ERROR);
        return contracts.selectPage(new Page<>(page, 20), new LambdaQueryWrapper<MaintenanceContract>()
                .eq(supplierId != null, MaintenanceContract::getSupplierId, supplierId)
                .orderByDesc(MaintenanceContract::getId));
    }

    @Transactional
    public MaintenanceContract saveContract(Long id, ContractInput input) {
        AccessGuard.requireRole("ADMIN");
        if (input == null || input.supplierId() == null || input.startsOn() == null || input.endsOn() == null
                || input.endsOn().isBefore(input.startsOn()) || input.paymentDays() == null
                || input.paymentDays() < 0 || input.paymentDays() > 3650
                || !("ACTIVE".equals(input.status()) || "DISABLED".equals(input.status())))
            throw new BizException(ErrorCode.PARAM_ERROR);
        requireText(input.contractNo(), 64);
        requireText(input.title(), 120);
        requireText(input.terms(), 2000);
        // 与采购创建保持供应商、合同的加锁顺序。
        MaintenanceSupplier supplier = lockSupplier(input.supplierId());
        MaintenanceContract contract = id == null ? new MaintenanceContract() : lockContract(id);
        if (id != null && !Objects.equals(contract.getSupplierId(), supplier.getId()))
            throw new BizException(ErrorCode.PARAM_ERROR, "合同所属供应商不能变更");
        if ("ACTIVE".equals(input.status()) && !"ACTIVE".equals(supplier.getStatus()))
            throw new BizException(ErrorCode.PARAM_ERROR, "供应商已停用");
        contract.setSupplierId(supplier.getId());
        contract.setContractNo(input.contractNo().trim());
        contract.setTitle(input.title().trim());
        contract.setStartsOn(input.startsOn());
        contract.setEndsOn(input.endsOn());
        contract.setPaymentDays(input.paymentDays());
        contract.setTerms(input.terms().trim());
        contract.setStatus(input.status());
        try {
            if (id == null) {
                contract.setId(ids.nextId());
                contracts.insert(contract);
            } else {
                contracts.updateById(contract);
            }
        } catch (DuplicateKeyException duplicate) {
            throw new BizException(ErrorCode.PARAM_ERROR, "合同编号已存在");
        }
        return contract;
    }

    public List<MaintenanceSupplier> suppliers() {
        AccessGuard.requireRole("ADMIN");
        return suppliers.selectList(new LambdaQueryWrapper<MaintenanceSupplier>()
                .orderByAsc(MaintenanceSupplier::getSupplierCode));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SupplierPerformance performance(Long supplierId) {
        AccessGuard.requireRole("ADMIN");
        if (supplierId == null) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceSupplier supplier = suppliers.selectById(supplierId);
        if (supplier == null) throw new BizException(ErrorCode.NOT_FOUND);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        return new SupplierPerformance(supplier, today, purchases.performance(AccessGuard.tenantId(), supplierId, today));
    }

    public Page<MaintenanceQuote> quotes(Long supplierId, Long materialId, int page) {
        AccessGuard.requireRole("ADMIN");
        if (page < 1 || page > 10000) throw new BizException(ErrorCode.PARAM_ERROR);
        return quotes.selectPage(new Page<>(page, 20), new LambdaQueryWrapper<MaintenanceQuote>()
                .eq(supplierId != null, MaintenanceQuote::getSupplierId, supplierId)
                .eq(materialId != null, MaintenanceQuote::getMaterialId, materialId)
                .orderByDesc(MaintenanceQuote::getId));
    }

    public Page<QuoteComparison> compareQuotes(Long materialId, int quantity, int page) {
        AccessGuard.requireRole("ADMIN");
        if (materialId == null || quantity < 1 || quantity > 10000 || page < 1 || page > 10000)
            throw new BizException(ErrorCode.PARAM_ERROR);
        return quotes.compare(new Page<>(page, 20), AccessGuard.tenantId(), materialId, quantity,
                LocalDate.now(ZoneId.of("Asia/Shanghai")));
    }

    @Transactional
    public MaintenanceQuote createQuote(QuoteInput input) {
        AccessGuard.requireRole("ADMIN");
        if (input == null || input.supplierId() == null || input.materialId() == null || input.unitPrice() == null
                || input.unitPrice().signum() < 0 || input.unitPrice().compareTo(new BigDecimal("999999.99")) > 0
                || input.unitPrice().stripTrailingZeros().scale() > 2 || input.minQuantity() == null
                || input.minQuantity() < 1 || input.minQuantity() > 10000 || input.leadDays() == null
                || input.leadDays() < 0 || input.leadDays() > 365 || input.validFrom() == null || input.validUntil() == null
                || input.validUntil().isBefore(input.validFrom()) || input.note() != null && input.note().length() > 500)
            throw new BizException(ErrorCode.PARAM_ERROR);
        requireText(input.quoteNo(), 64);
        MaintenanceSupplier supplier = lockSupplier(input.supplierId());
        MaintenanceMaterial material = materials.selectById(input.materialId());
        if (!"ACTIVE".equals(supplier.getStatus()) || material == null || !"ACTIVE".equals(material.getStatus()))
            throw new BizException(ErrorCode.PARAM_ERROR, "请选择启用的供应商和材料");
        MaintenanceQuote quote = new MaintenanceQuote();
        quote.setId(ids.nextId());
        quote.setSupplierId(supplier.getId());
        quote.setMaterialId(material.getId());
        quote.setQuoteNo(input.quoteNo().trim());
        quote.setUnitPrice(input.unitPrice().setScale(2));
        quote.setMinQuantity(input.minQuantity());
        quote.setLeadDays(input.leadDays());
        quote.setValidFrom(input.validFrom());
        quote.setValidUntil(input.validUntil());
        quote.setNote(input.note());
        quote.setStatus("ACTIVE");
        try { quotes.insert(quote); }
        catch (DuplicateKeyException duplicate) { throw new BizException(ErrorCode.PARAM_ERROR, "报价编号已存在"); }
        return quote;
    }

    @Transactional
    public MaintenanceQuote quoteStatus(Long id, String status) {
        AccessGuard.requireRole("ADMIN");
        if (!("ACTIVE".equals(status) || "DISABLED".equals(status))) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceQuote quote = quotes.selectById(id);
        if (quote == null) throw new BizException(ErrorCode.NOT_FOUND);
        // 与采购创建统一先锁供应商，再锁报价，报价的供应商和材料在创建后固定。
        MaintenanceSupplier supplier = lockSupplier(quote.getSupplierId());
        quote = lockQuote(id);
        if ("ACTIVE".equals(status) && !"ACTIVE".equals(supplier.getStatus()))
            throw new BizException(ErrorCode.PARAM_ERROR, "供应商已停用");
        quote.setStatus(status);
        quotes.updateById(quote);
        return quote;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SupplierReconciliation reconciliation(Long supplierId, String view, int page) {
        AccessGuard.requireRole("ADMIN");
        if (supplierId == null || view == null || page < 1 || page > 10000
                || !List.of("ALL", "UNPAID", "OVERDUE", "DIFFERENCE").contains(view))
            throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceSupplier supplier = suppliers.selectById(supplierId);
        if (supplier == null) throw new BizException(ErrorCode.NOT_FOUND);
        LocalDate asOfDate = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        long tenantId = AccessGuard.tenantId();
        return new SupplierReconciliation(supplier, asOfDate,
                purchases.reconciliationSummary(tenantId, supplierId, asOfDate),
                purchases.reconciliationPurchases(new Page<>(page, 20), tenantId, supplierId, asOfDate, view));
    }

    @Transactional
    public MaintenanceSupplier saveSupplier(Long id, SupplierInput input) {
        AccessGuard.requireRole("ADMIN");
        requireText(input.supplierCode(), 64);
        requireText(input.name(), 120);
        requireText(input.contactName(), 64);
        requireText(input.contactPhone(), 32);
        if (!input.contactPhone().matches("[0-9+() -]{5,32}")
                || input.serviceScope() != null && input.serviceScope().length() > 500
                || !("ACTIVE".equals(input.status()) || "DISABLED".equals(input.status()))) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceSupplier supplier = id == null ? new MaintenanceSupplier() : lockSupplier(id);
        supplier.setSupplierCode(input.supplierCode().trim());
        supplier.setName(input.name().trim());
        supplier.setContactName(input.contactName().trim());
        supplier.setContactPhone(input.contactPhone().trim());
        supplier.setServiceScope(input.serviceScope());
        supplier.setStatus(input.status());
        try {
            if (id == null) {
                supplier.setId(ids.nextId());
                suppliers.insert(supplier);
            } else {
                suppliers.updateById(supplier);
            }
        } catch (DuplicateKeyException duplicate) {
            throw new BizException(ErrorCode.PARAM_ERROR, "供应商编号已存在");
        }
        return supplier;
    }

    public Page<MaintenancePurchase> purchases(String status, int page) {
        AccessGuard.requireRole("ADMIN");
        if (page < 1 || page > 10000 || status != null && !status.isBlank()
                && !List.of("OPEN", "PARTIAL", "RECEIVED", "CANCELLED").contains(status)) throw new BizException(ErrorCode.PARAM_ERROR);
        return purchases.selectPage(new Page<>(page, 20), new LambdaQueryWrapper<MaintenancePurchase>()
                .eq(status != null && !status.isBlank(), MaintenancePurchase::getStatus, status)
                .orderByDesc(MaintenancePurchase::getId));
    }

    @Transactional(readOnly = true)
    public PurchaseDetail detail(Long id) {
        AccessGuard.requireRole("ADMIN");
        MaintenancePurchase purchase = purchases.selectById(id);
        if (purchase == null) throw new BizException(ErrorCode.NOT_FOUND);
        return new PurchaseDetail(purchase, purchaseItems(id), payments.selectList(
                new LambdaQueryWrapper<MaintenancePurchasePayment>()
                        .eq(MaintenancePurchasePayment::getPurchaseId, id)
                        .orderByAsc(MaintenancePurchasePayment::getId)),
                purchase.getTotalAmount().subtract(purchase.getPaidAmount()),
                receipts.selectList(new LambdaQueryWrapper<MaintenancePurchaseReceipt>()
                        .eq(MaintenancePurchaseReceipt::getPurchaseId, id).orderByAsc(MaintenancePurchaseReceipt::getId)),
                receiptLines.selectList(new LambdaQueryWrapper<MaintenancePurchaseReceiptLine>()
                        .eq(MaintenancePurchaseReceiptLine::getPurchaseId, id).orderByAsc(MaintenancePurchaseReceiptLine::getId)));
    }

    @Transactional
    public MaintenancePurchase create(PurchaseInput input) {
        AccessGuard.requireRole("ADMIN");
        if (input == null) throw new BizException(ErrorCode.PARAM_ERROR);
        requireText(input.requestId(), 64);
        if (!input.requestId().matches("[a-zA-Z0-9-]{16,64}") || input.lines() == null || input.lines().isEmpty()
                || input.lines().size() > 100 || input.note() != null && input.note().length() > 500)
            throw new BizException(ErrorCode.PARAM_ERROR);
        Set<Long> materialIds = new HashSet<>();
        for (PurchaseLine line : input.lines()) {
            if (line == null || line.materialId() == null || !materialIds.add(line.materialId())
                    || line.quantity() == null || line.quantity() < 1 || line.quantity() > 10000
                    || line.unitPrice() == null || line.unitPrice().signum() < 0
                    || line.unitPrice().compareTo(new BigDecimal("999999.99")) > 0
                    || line.unitPrice().stripTrailingZeros().scale() > 2) throw new BizException(ErrorCode.PARAM_ERROR);
        }
        // 同一供应商的重复创建请求在锁后读取，避免并发重试创建两张采购单。
        MaintenanceSupplier supplier = lockSupplier(input.supplierId());
        MaintenancePurchase existing = purchases.selectOne(new LambdaQueryWrapper<MaintenancePurchase>()
                .eq(MaintenancePurchase::getRequestId, input.requestId()));
        if (existing != null) {
            requireSamePurchase(existing, input);
            return existing;
        }
        if (!"ACTIVE".equals(supplier.getStatus())) throw new BizException(ErrorCode.PARAM_ERROR, "供应商已停用");
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        if (input.expectedDeliveryOn() != null && input.expectedDeliveryOn().isBefore(today))
            throw new BizException(ErrorCode.PARAM_ERROR, "承诺到货日期应为当日或未来日期");
        MaintenanceContract contract = null;
        if (input.contractId() != null) {
            contract = lockContract(input.contractId());
            if (!Objects.equals(contract.getSupplierId(), supplier.getId()) || !"ACTIVE".equals(contract.getStatus())
                    || today.isBefore(contract.getStartsOn()) || today.isAfter(contract.getEndsOn()))
                throw new BizException(ErrorCode.PARAM_ERROR, "请选择该供应商有效期内的启用合同");
        }
        MaintenancePurchase purchase = new MaintenancePurchase();
        purchase.setId(ids.nextId());
        purchase.setPurchaseNo("PO" + purchase.getId());
        purchase.setRequestId(input.requestId());
        purchase.setCreatorId(AccessGuard.userId());
        purchase.setSupplierId(supplier.getId());
        purchase.setSupplierCode(supplier.getSupplierCode());
        purchase.setSupplierName(supplier.getName());
        if (contract != null) {
            purchase.setContractId(contract.getId());
            purchase.setContractNo(contract.getContractNo());
            purchase.setContractTitle(contract.getTitle());
            purchase.setContractTerms(contract.getTerms());
            purchase.setPaymentDays(contract.getPaymentDays());
        }
        purchase.setNote(input.note());
        purchase.setStatus("OPEN");
        purchase.setExpectedDeliveryOn(input.expectedDeliveryOn());
        purchase.setRequestedDeliveryOn(input.expectedDeliveryOn());
        List<MaintenancePurchaseItem> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (PurchaseLine line : input.lines()) {
            MaintenanceMaterial material = materials.selectById(line.materialId());
            if (material == null || !"ACTIVE".equals(material.getStatus())) throw new BizException(ErrorCode.NOT_FOUND);
            MaintenancePurchaseItem item = new MaintenancePurchaseItem();
            item.setId(ids.nextId());
            item.setPurchaseId(purchase.getId());
            item.setMaterialId(material.getId());
            item.setMaterialCode(material.getMaterialCode());
            item.setMaterialName(material.getName());
            item.setUnit(material.getUnit());
            item.setQuantity(line.quantity());
            item.setReceivedQuantity(0);
            item.setRejectedQuantity(0);
            if (line.quoteId() != null) {
                MaintenanceQuote quote = lockQuote(line.quoteId());
                if (!Objects.equals(quote.getSupplierId(), supplier.getId())
                        || !Objects.equals(quote.getMaterialId(), material.getId()) || !"ACTIVE".equals(quote.getStatus())
                        || today.isBefore(quote.getValidFrom()) || today.isAfter(quote.getValidUntil())
                        || line.quantity() < quote.getMinQuantity() || line.unitPrice().compareTo(quote.getUnitPrice()) != 0)
                    throw new BizException(ErrorCode.PARAM_ERROR, "报价供应商、材料、有效期、起订量或单价不匹配");
                item.setQuoteId(quote.getId());
                item.setQuoteNo(quote.getQuoteNo());
                item.setQuoteLeadDays(quote.getLeadDays());
                LocalDate quotedDeliveryOn = today.plusDays(quote.getLeadDays());
                if (input.expectedDeliveryOn() == null && (purchase.getExpectedDeliveryOn() == null
                        || quotedDeliveryOn.isAfter(purchase.getExpectedDeliveryOn())))
                    purchase.setExpectedDeliveryOn(quotedDeliveryOn);
            }
            item.setUnitPrice(line.unitPrice().setScale(2));
            item.setLineAmount(item.getUnitPrice().multiply(BigDecimal.valueOf(line.quantity())));
            item.setStockOperationId("purchase-stock-" + item.getId());
            total = total.add(item.getLineAmount());
            lines.add(item);
        }
        purchase.setTotalAmount(total);
        purchase.setPaidAmount(BigDecimal.ZERO.setScale(2));
        try {
            purchases.insert(purchase);
        } catch (DuplicateKeyException duplicate) {
            throw new BizException(ErrorCode.PARAM_ERROR, "采购请求编号已被其他请求使用");
        }
        for (MaintenancePurchaseItem item : lines) items.insert(item);
        return purchase;
    }

    @Transactional
    public MaintenancePurchase receive(Long id) {
        AccessGuard.requireRole("ADMIN");
        MaintenancePurchase purchase = lockPurchase(id);
        if ("RECEIVED".equals(purchase.getStatus())) return purchase;
        List<ReceiptLine> remaining = purchaseItems(id).stream()
                .filter(item -> item.getReceivedQuantity() < item.getQuantity())
                .map(item -> new ReceiptLine(item.getId(), item.getQuantity() - item.getReceivedQuantity(), 0)).toList();
        return applyReceipt(purchase, new ReceiptInput("full-receipt-request-" + id, "整单剩余材料验收入库", remaining));
    }

    @Transactional
    public MaintenancePurchase receiveLines(Long id, ReceiptInput input) {
        AccessGuard.requireRole("ADMIN");
        return applyReceipt(lockPurchase(id), input);
    }

    private MaintenancePurchase applyReceipt(MaintenancePurchase purchase, ReceiptInput input) {
        if (input == null || input.requestId() == null || !input.requestId().matches("[a-zA-Z0-9-]{16,64}")
                || input.lines() == null || input.lines().isEmpty() || input.lines().size() > 100
                || input.note() != null && input.note().length() > 500) throw new BizException(ErrorCode.PARAM_ERROR);
        Map<Long, ReceiptLine> requested = new HashMap<>();
        for (ReceiptLine line : input.lines()) {
            if (line == null || line.itemId() == null || requested.put(line.itemId(), line) != null
                    || line.acceptedQuantity() == null || line.rejectedQuantity() == null
                    || line.acceptedQuantity() < 0 || line.rejectedQuantity() < 0
                    || line.acceptedQuantity() > 10000 || line.rejectedQuantity() > 10000
                    || line.acceptedQuantity() + line.rejectedQuantity() == 0)
                throw new BizException(ErrorCode.PARAM_ERROR);
            if (line.rejectedQuantity() > 0) requireText(input.note(), 500);
        }
        MaintenancePurchaseReceipt existing = receipts.selectOne(new LambdaQueryWrapper<MaintenancePurchaseReceipt>()
                .eq(MaintenancePurchaseReceipt::getPurchaseId, purchase.getId())
                .eq(MaintenancePurchaseReceipt::getRequestId, input.requestId()));
        if (existing != null) {
            List<MaintenancePurchaseReceiptLine> saved = receiptLines.selectList(new LambdaQueryWrapper<MaintenancePurchaseReceiptLine>()
                    .eq(MaintenancePurchaseReceiptLine::getReceiptId, existing.getId()));
            if (!Objects.equals(existing.getNote(), input.note()) || !Objects.equals(existing.getReceiverId(), AccessGuard.userId())
                    || saved.size() != requested.size()) throw new BizException(ErrorCode.PARAM_ERROR);
            for (MaintenancePurchaseReceiptLine savedLine : saved) {
                ReceiptLine line = requested.get(savedLine.getItemId());
                if (line == null || !Objects.equals(line.acceptedQuantity(), savedLine.getAcceptedQuantity())
                        || !Objects.equals(line.rejectedQuantity(), savedLine.getRejectedQuantity()))
                    throw new BizException(ErrorCode.PARAM_ERROR);
            }
            return purchase;
        }
        if (!("OPEN".equals(purchase.getStatus()) || "PARTIAL".equals(purchase.getStatus())))
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        List<MaintenancePurchaseItem> lines = purchaseItems(purchase.getId());
        if (!lines.stream().map(MaintenancePurchaseItem::getId).toList().containsAll(requested.keySet()))
            throw new BizException(ErrorCode.PARAM_ERROR, "验收明细应属于当前采购单");
        MaintenancePurchaseReceipt receipt = new MaintenancePurchaseReceipt();
        receipt.setId(ids.nextId());
        receipt.setPurchaseId(purchase.getId());
        receipt.setRequestId(input.requestId());
        receipt.setReceiverId(AccessGuard.userId());
        receipt.setNote(input.note());
        receipts.insert(receipt);
        // 跨采购单验收统一按材料编号加锁，批次及库存、成本、明细累计数量同事务提交。
        lines.sort(Comparator.comparing(MaintenancePurchaseItem::getMaterialId));
        for (MaintenancePurchaseItem item : lines) {
            ReceiptLine line = requested.get(item.getId());
            if (line == null) continue;
            int remaining = item.getQuantity() - item.getReceivedQuantity();
            if (line.acceptedQuantity() + line.rejectedQuantity() > remaining
                    || item.getRejectedQuantity() > Integer.MAX_VALUE - line.rejectedQuantity())
                throw new BizException(ErrorCode.PARAM_ERROR, "本次送验数量超过尚未验收合格数量");
            MaintenancePurchaseReceiptLine savedLine = new MaintenancePurchaseReceiptLine();
            savedLine.setId(ids.nextId());
            savedLine.setPurchaseId(purchase.getId());
            savedLine.setReceiptId(receipt.getId());
            savedLine.setItemId(item.getId());
            savedLine.setMaterialId(item.getMaterialId());
            savedLine.setAcceptedQuantity(line.acceptedQuantity());
            savedLine.setRejectedQuantity(line.rejectedQuantity());
            receiptLines.insert(savedLine);
            if (line.acceptedQuantity() > 0)
                maintenance.restockMaterial(item.getMaterialId(), "receipt-stock-" + savedLine.getId(), line.acceptedQuantity(),
                        "采购入库 " + purchase.getPurchaseNo(), item.getUnitPrice());
            item.setReceivedQuantity(item.getReceivedQuantity() + line.acceptedQuantity());
            item.setRejectedQuantity(item.getRejectedQuantity() + line.rejectedQuantity());
            items.updateById(item);
        }
        boolean complete = lines.stream().allMatch(item -> item.getQuantity().equals(item.getReceivedQuantity()));
        purchase.setStatus(complete ? "RECEIVED" : "PARTIAL");
        if (complete) {
            purchase.setReceiverId(AccessGuard.userId());
            purchase.setReceivedAt(LocalDateTime.now(ZoneId.of("Asia/Shanghai")));
            if (purchase.getPaymentDays() != null)
                purchase.setPaymentDueOn(purchase.getReceivedAt().toLocalDate().plusDays(purchase.getPaymentDays()));
        }
        purchases.updateById(purchase);
        return purchase;
    }

    @Transactional
    public MaintenancePurchase cancel(Long id, String reason) {
        AccessGuard.requireRole("ADMIN");
        requireText(reason, 500);
        MaintenancePurchase purchase = lockPurchase(id);
        if ("CANCELLED".equals(purchase.getStatus())) {
            if (!Objects.equals(purchase.getCancelReason(), reason)) throw new BizException(ErrorCode.PARAM_ERROR);
            return purchase;
        }
        if (!"OPEN".equals(purchase.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        purchase.setStatus("CANCELLED");
        purchase.setCancelReason(reason);
        purchase.setCancelledBy(AccessGuard.userId());
        purchase.setCancelledAt(LocalDateTime.now());
        purchases.updateById(purchase);
        return purchase;
    }

    @Transactional
    public MaintenancePurchasePayment recordPayment(Long id, PaymentInput input) {
        AccessGuard.requireRole("ADMIN");
        if (input == null || input.amount() == null || input.amount().signum() <= 0
                || input.amount().stripTrailingZeros().scale() > 2
                || input.note() != null && input.note().length() > 500)
            throw new BizException(ErrorCode.PARAM_ERROR);
        requireText(input.requestId(), 64);
        requireText(input.paymentReference(), 100);
        if (!input.requestId().matches("[a-zA-Z0-9-]{16,64}")) throw new BizException(ErrorCode.PARAM_ERROR);
        // 采购行锁串行化付款登记，流水与累计已付金额在同一事务中提交。
        MaintenancePurchase purchase = lockPurchase(id);
        MaintenancePurchasePayment existing = payments.selectOne(new LambdaQueryWrapper<MaintenancePurchasePayment>()
                .eq(MaintenancePurchasePayment::getPurchaseId, id)
                .eq(MaintenancePurchasePayment::getRequestId, input.requestId()));
        if (existing != null) {
            if (existing.getAmount().compareTo(input.amount()) != 0
                    || !Objects.equals(existing.getPaymentReference(), input.paymentReference().trim())
                    || !Objects.equals(existing.getNote(), input.note())
                    || !Objects.equals(existing.getRecorderId(), AccessGuard.userId()))
                throw new BizException(ErrorCode.PARAM_ERROR, "付款请求编号已用于不同的登记内容");
            return existing;
        }
        if (!"RECEIVED".equals(purchase.getStatus()))
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW, "采购单验收入库后才可登记付款");
        BigDecimal paidAmount = purchase.getPaidAmount().add(input.amount());
        if (paidAmount.compareTo(purchase.getTotalAmount()) > 0)
            throw new BizException(ErrorCode.PARAM_ERROR, "付款金额超过采购单待付余额");
        MaintenancePurchasePayment payment = new MaintenancePurchasePayment();
        payment.setId(ids.nextId());
        payment.setPurchaseId(id);
        payment.setRequestId(input.requestId());
        payment.setAmount(input.amount().setScale(2));
        payment.setPaymentReference(input.paymentReference().trim());
        payment.setNote(input.note());
        payment.setRecorderId(AccessGuard.userId());
        try {
            payments.insert(payment);
        } catch (DuplicateKeyException duplicate) {
            throw new BizException(ErrorCode.PARAM_ERROR, "该采购单的付款凭证已登记");
        }
        purchase.setPaidAmount(paidAmount);
        purchases.updateById(purchase);
        return payment;
    }

    private void requireSamePurchase(MaintenancePurchase existing, PurchaseInput input) {
        if (!Objects.equals(existing.getCreatorId(), AccessGuard.userId())
                || !Objects.equals(existing.getSupplierId(), input.supplierId())
                || !Objects.equals(existing.getContractId(), input.contractId())
                || !Objects.equals(existing.getRequestedDeliveryOn(), input.expectedDeliveryOn())
                || !Objects.equals(existing.getNote(), input.note())) throw new BizException(ErrorCode.PARAM_ERROR);
        List<MaintenancePurchaseItem> saved = purchaseItems(existing.getId());
        Map<Long, PurchaseLine> requested = new HashMap<>();
        input.lines().forEach(line -> requested.put(line.materialId(), line));
        if (saved.size() != requested.size()) throw new BizException(ErrorCode.PARAM_ERROR);
        for (MaintenancePurchaseItem item : saved) {
            PurchaseLine line = requested.get(item.getMaterialId());
            if (line == null || !Objects.equals(item.getQuantity(), line.quantity())
                    || !Objects.equals(item.getQuoteId(), line.quoteId())
                    || item.getUnitPrice().compareTo(line.unitPrice()) != 0) throw new BizException(ErrorCode.PARAM_ERROR);
        }
    }

    private MaintenanceQuote lockQuote(Long id) {
        MaintenanceQuote quote = quotes.selectOne(new LambdaQueryWrapper<MaintenanceQuote>()
                .eq(MaintenanceQuote::getId, id).last("FOR UPDATE"));
        if (quote == null) throw new BizException(ErrorCode.NOT_FOUND);
        return quote;
    }

    private List<MaintenancePurchaseItem> purchaseItems(Long purchaseId) {
        return items.selectList(new LambdaQueryWrapper<MaintenancePurchaseItem>()
                .eq(MaintenancePurchaseItem::getPurchaseId, purchaseId).orderByAsc(MaintenancePurchaseItem::getId));
    }

    private MaintenanceContract lockContract(Long id) {
        MaintenanceContract contract = contracts.selectOne(new LambdaQueryWrapper<MaintenanceContract>()
                .eq(MaintenanceContract::getId, id).last("FOR UPDATE"));
        if (contract == null) throw new BizException(ErrorCode.NOT_FOUND);
        return contract;
    }

    private MaintenancePurchase lockPurchase(Long id) {
        MaintenancePurchase purchase = purchases.selectOne(new LambdaQueryWrapper<MaintenancePurchase>()
                .eq(MaintenancePurchase::getId, id).last("FOR UPDATE"));
        if (purchase == null) throw new BizException(ErrorCode.NOT_FOUND);
        return purchase;
    }

    private MaintenanceSupplier lockSupplier(Long id) {
        if (id == null) throw new BizException(ErrorCode.PARAM_ERROR);
        MaintenanceSupplier supplier = suppliers.selectOne(new LambdaQueryWrapper<MaintenanceSupplier>()
                .eq(MaintenanceSupplier::getId, id).last("FOR UPDATE"));
        if (supplier == null) throw new BizException(ErrorCode.NOT_FOUND);
        return supplier;
    }

    private void requireText(String value, int maxLength) {
        if (value == null || value.isBlank() || value.length() > maxLength) throw new BizException(ErrorCode.PARAM_ERROR);
    }
}
