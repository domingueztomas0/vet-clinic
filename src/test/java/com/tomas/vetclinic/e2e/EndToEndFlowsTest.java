package com.tomas.vetclinic.e2e;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.tomas.vetclinic.appointment.AppointmentStatus;
import com.tomas.vetclinic.e2e.E2eClient.Household;
import com.tomas.vetclinic.e2e.E2eClient.VetAccount;
import com.tomas.vetclinic.employee.Employee;
import com.tomas.vetclinic.security.TestUsers;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Black-box flows of TASK.md section 6 through real HTTP calls (the transitions, line items, prescriptions and payments
 * all go through their endpoints). Each flow creates its own uniquely named data and its own vet, and never asserts a
 * global count.
 */
@SpringBootTest
@AutoConfigureMockMvc
class EndToEndFlowsTest {

	private static final String VET_PASSWORD = "VetPassw0rd!";

	private static final String STATUS_CHANGE = "STATUS_CHANGE";

	private static final String STATUS_ROLLBACK = "STATUS_ROLLBACK";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private TestUsers testUsers;

	/** The user who performed an action: the id and username the audit row must carry. */
	private record Actor(long id, String username) {
	}

	/** One audit row the flow expects, registered by the helper that performed the action. */
	private record ExpectedAudit(String action, String oldValue, String newValue, Actor actor) {
	}

	private E2eClient client;

	private final List<ExpectedAudit> expected = new ArrayList<>();

	private Employee adminEmployee;

	private Actor admin;

	private String adminBearer;

	private void startAsAdmin() throws Exception {
		client = new E2eClient(mockMvc);
		adminEmployee = testUsers.createAdmin();
		admin = new Actor(adminEmployee.getId(), adminEmployee.getUsername());
		adminBearer = client.login(adminEmployee.getUsername(), TestUsers.PASSWORD);
	}

	// ---- Flow 1: the main story -------------------------------------------------------------------------------

	@Test
	void runsTheWholeVisitFromRegistrationToClosedAndKeepsTheHistoryAfterTheOwnerIsDeleted() throws Exception {
		startAsAdmin();
		VetAccount vetAccount = client.createVetEmployee(adminBearer, VET_PASSWORD);
		String vetBearer = client.login(vetAccount.username(), vetAccount.password());
		Actor vet = new Actor(vetAccount.id(), vetAccount.username());
		Household household = client.createHousehold(adminBearer);
		long serviceId = client.createService(adminBearer, "50.00");
		long medicationId = client.createMedication(adminBearer, "10.00");
		long id = client.book(adminBearer, household.petId(), vetAccount.id());

		client.get("/api/appointments/" + id, adminBearer).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("BOOKED"))
				.andExpect(jsonPath("$.responsibleAdminId").value(admin.id()))
				.andExpect(jsonPath("$.vet.id").value(vetAccount.id()));

		// Search finds the owner and the pet by phone, chip, owner name and pet name while they are active.
		assertSearchFinds(vetBearer, "phone", household.phone(), household);
		assertSearchFinds(vetBearer, "chip", household.chip(), household);
		assertSearchFinds(adminBearer, "ownerName", household.ownerName(), household);
		assertSearchFinds(adminBearer, "petName", household.petName(), household);
		assertSearchFinds(adminBearer, "q", household.phone(), household);

		// Check in (ADMIN), start (VET), record the clinical notes.
		move(admin, adminBearer, id, AppointmentStatus.BOOKED, AppointmentStatus.CHECKED_IN, null, STATUS_CHANGE);
		move(vet, vetBearer, id, AppointmentStatus.CHECKED_IN, AppointmentStatus.IN_PROGRESS, null, STATUS_CHANGE);
		client.notes(vetBearer, id, "Limping since Monday, no trauma seen", "Sprained left hind paw")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.anamnesis").value("Limping since Monday, no trauma seen"))
				.andExpect(jsonPath("$.diagnosis").value("Sprained left hind paw"));

		// Line items: 2 x 50.00 service and 3 x 10.00 medication, plus a mistaken item that is removed again.
		added(vet, client.addServiceItem(vetBearer, id, serviceId, 2), "0.00", "100.00");
		added(vet, client.addMedicationItem(vetBearer, id, medicationId, 3), "100.00", "130.00");
		ResultActions mistaken = client.addServiceItem(vetBearer, id, serviceId, 1);
		added(vet, mistaken, "130.00", "180.00");
		long mistakenItemId = E2eClient.<Number>read(mistaken, "$.lineItems[2].id").longValue();
		client.removeLineItem(vetBearer, id, mistakenItemId).andExpect(status().isOk())
				.andExpect(content().string(containsString("\"total\":130.00")));
		expected.add(new ExpectedAudit("LINE_ITEM_REMOVED", totals("180.00", "180.00"), totals("130.00", "130.00"),
				vet));

		// A prescription changes no amount and writes no audit row.
		client.addPrescription(vetBearer, id, medicationId).andExpect(status().isCreated())
				.andExpect(jsonPath("$.prescriptions.length()").value(1))
				.andExpect(jsonPath("$.prescriptions[0].medicationId").value(medicationId));

		// Put the visit on hold with a reason, resume it, mark it ready.
		move(vet, vetBearer, id, AppointmentStatus.IN_PROGRESS, AppointmentStatus.ON_HOLD,
				"Waiting for the lab results", STATUS_CHANGE);
		move(vet, vetBearer, id, AppointmentStatus.ON_HOLD, AppointmentStatus.IN_PROGRESS, null, STATUS_CHANGE);
		move(vet, vetBearer, id, AppointmentStatus.IN_PROGRESS, AppointmentStatus.READY, null, STATUS_CHANGE);

		// Mid-flow the owner is protected by the open appointment.
		client.get("/api/owners?size=100&sort=id,desc", adminBearer).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[?(@.id == " + household.ownerId() + ")]").isNotEmpty());
		client.get("/api/pets?size=100&sort=id,desc", adminBearer).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[?(@.id == " + household.petId() + ")]").isNotEmpty());
		client.deleteOwner(adminBearer, household.ownerId()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409));
		client.get("/api/owners/" + household.ownerId(), adminBearer).andExpect(status().isOk())
				.andExpect(jsonPath("$.deleted").value(false));

		// Two partial payments bring the balance to exactly zero, then PAID and CLOSED.
		paid(id, "100.00", "130.00", "30.00");
		paid(id, "30.00", "30.00", "0.00");
		client.get("/api/appointments/" + id, adminBearer).andExpect(status().isOk())
				.andExpect(content().string(containsString("\"balance\":0.00")))
				.andExpect(content().string(containsString("\"total\":130.00")));
		move(admin, adminBearer, id, AppointmentStatus.READY, AppointmentStatus.PAID, null, STATUS_CHANGE);
		move(admin, adminBearer, id, AppointmentStatus.PAID, AppointmentStatus.CLOSED, null, STATUS_CHANGE);

		// With the visit closed the owner can be deleted and disappears from lists and search.
		client.deleteOwner(adminBearer, household.ownerId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(household.ownerId()))
				.andExpect(jsonPath("$.deleted").value(true));
		client.get("/api/owners?size=100&sort=id,desc", adminBearer).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[?(@.id == " + household.ownerId() + ")]").isEmpty());
		client.get("/api/owners/" + household.ownerId(), adminBearer).andExpect(status().isNotFound());
		client.get("/api/pets?size=100&sort=id,desc", adminBearer).andExpect(status().isOk())
				.andExpect(jsonPath("$.content[?(@.id == " + household.petId() + ")]").isEmpty());
		client.get("/api/pets?ownerId=" + household.ownerId(), adminBearer).andExpect(status().isOk())
				.andExpect(jsonPath("$.content.length()").value(0));
		for (String[] query : new String[][] { { "phone", household.phone() }, { "chip", household.chip() },
				{ "ownerName", household.ownerName() }, { "petName", household.petName() },
				{ "q", household.phone() } }) {
			client.search(adminBearer, query[0], query[1]).andExpect(status().isOk())
					.andExpect(jsonPath("$.owners.length()").value(0))
					.andExpect(jsonPath("$.pets.length()").value(0));
		}

		// The appointment and the pet history still carry the whole medical record.
		for (String bearer : List.of(adminBearer, vetBearer)) {
			assertCompleteRecord(client.get("/api/appointments/" + id, bearer), "$", id);
			ResultActions history = client.get("/api/pets/" + household.petId() + "/history", bearer);
			history.andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1))
					.andExpect(jsonPath("$.page.totalElements").value(1));
			assertCompleteRecord(history, "$.content[0]", id);
		}

		assertAuditTrailMatchesTheActionsPerformed(id);
		assertThat(client.responseBodies()).isNotEmpty()
				.allSatisfy(body -> assertThat(body.toLowerCase()).doesNotContain("password"));
	}

	// ---- Flow 2: cancellation ---------------------------------------------------------------------------------

	@Test
	void cancelsFromBookedAndFromCheckedInWithAReasonAndNothingLeavesCancelled() throws Exception {
		startAsAdmin();
		VetAccount vetAccount = client.createVetEmployee(adminBearer, VET_PASSWORD);
		String vetBearer = client.login(vetAccount.username(), vetAccount.password());
		Household household = client.createHousehold(adminBearer);
		long fromBooked = client.book(adminBearer, household.petId(), vetAccount.id());
		long fromCheckedIn = client.book(adminBearer, household.petId(), vetAccount.id());
		client.transition(adminBearer, fromCheckedIn, AppointmentStatus.CHECKED_IN, null).andExpect(status().isOk());

		// Cancelling needs a reason, and a rejected attempt changes nothing.
		for (long id : new long[] { fromBooked, fromCheckedIn }) {
			long rowsBefore = auditCount(id);
			client.transition(adminBearer, id, AppointmentStatus.CANCELLED, null).andExpect(status().isConflict());
			client.transition(adminBearer, id, AppointmentStatus.CANCELLED, "   ").andExpect(status().isConflict());
			assertThat(auditCount(id)).isEqualTo(rowsBefore);
		}
		client.get("/api/appointments/" + fromBooked, adminBearer).andExpect(jsonPath("$.status").value("BOOKED"));
		client.get("/api/appointments/" + fromCheckedIn, adminBearer)
				.andExpect(jsonPath("$.status").value("CHECKED_IN"));

		client.transition(adminBearer, fromBooked, AppointmentStatus.CANCELLED, "Owner moved abroad")
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
				.andExpect(jsonPath("$.cancellationReason").value("Owner moved abroad"));
		client.transition(adminBearer, fromCheckedIn, AppointmentStatus.CANCELLED, "Pet recovered by itself")
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"))
				.andExpect(jsonPath("$.cancellationReason").value("Pet recovered by itself"));
		client.get("/api/appointments/" + fromBooked, adminBearer)
				.andExpect(jsonPath("$.cancellationReason").value("Owner moved abroad"));

		// CANCELLED is terminal: no target is accepted for either role, rollbacks included.
		for (long id : new long[] { fromBooked, fromCheckedIn }) {
			long rowsBefore = auditCount(id);
			for (AppointmentStatus target : AppointmentStatus.values()) {
				client.transition(adminBearer, id, target, "Trying to reopen").andExpect(status().isConflict());
				client.transition(vetBearer, id, target, "Trying to reopen").andExpect(status().isConflict());
			}
			client.get("/api/appointments/" + id, adminBearer).andExpect(jsonPath("$.status").value("CANCELLED"));
			assertThat(auditCount(id)).as("no audit row for a rejected transition").isEqualTo(rowsBefore);
		}

		// Nothing is open any more, so the owner can be deleted.
		client.deleteOwner(adminBearer, household.ownerId()).andExpect(status().isOk())
				.andExpect(jsonPath("$.deleted").value(true));
		client.get("/api/pets/" + household.petId() + "/history", adminBearer).andExpect(status().isOk())
				.andExpect(jsonPath("$.page.totalElements").value(2));
		assertNoPasswordInAnyResponse();
	}

	// ---- Flow 3: rollback -------------------------------------------------------------------------------------

	@Test
	void rollsBackReadyAndPaidWithAReasonAndRefusesEverythingElse() throws Exception {
		startAsAdmin();
		VetAccount vetAccount = client.createVetEmployee(adminBearer, VET_PASSWORD);
		String vetBearer = client.login(vetAccount.username(), vetAccount.password());
		Household household = client.createHousehold(adminBearer);
		long id = readyAppointmentWithATotalOf100(vetAccount, vetBearer, household);

		// Refused rollbacks change nothing and write nothing.
		long rowsBefore = auditCount(id);
		client.transition(adminBearer, id, AppointmentStatus.IN_PROGRESS, null).andExpect(status().isConflict());
		client.transition(adminBearer, id, AppointmentStatus.IN_PROGRESS, "  ").andExpect(status().isConflict());
		client.transition(vetBearer, id, AppointmentStatus.IN_PROGRESS, "Forgot an item").andExpect(status().isConflict());
		client.get("/api/appointments/" + id, adminBearer).andExpect(jsonPath("$.status").value("READY"));
		assertThat(auditCount(id)).isEqualTo(rowsBefore);

		// READY back to IN_PROGRESS by the ADMIN with a reason, then forward again and paid in full.
		client.transition(adminBearer, id, AppointmentStatus.IN_PROGRESS, "Forgot an item").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("IN_PROGRESS"));
		client.transition(vetBearer, id, AppointmentStatus.READY, null).andExpect(status().isOk());
		client.pay(adminBearer, id, "100.00").andExpect(status().isCreated());
		client.transition(adminBearer, id, AppointmentStatus.PAID, null).andExpect(status().isOk());

		// PAID back to READY: a reason is needed and the payment stays.
		client.transition(adminBearer, id, AppointmentStatus.READY, null).andExpect(status().isConflict());
		client.transition(vetBearer, id, AppointmentStatus.READY, "Wrong amount").andExpect(status().isConflict());
		client.get("/api/appointments/" + id, adminBearer).andExpect(jsonPath("$.status").value("PAID"));
		client.transition(adminBearer, id, AppointmentStatus.READY, "Receipt had a typo").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("READY"))
				.andExpect(jsonPath("$.payments.length()").value(1))
				.andExpect(content().string(containsString("\"balance\":0.00")));

		// Both rollbacks are audited as rollbacks, written by the ADMIN, with the reason in the new value.
		List<Map<String, Object>> rollbacks = client.auditRows(adminBearer, id, "&action=" + STATUS_ROLLBACK);
		assertThat(rollbacks).hasSize(2);
		assertThat(rollbacks.get(0)).containsEntry("oldValue", "PAID")
				.containsEntry("newValue", "READY (reason: Receipt had a typo)")
				.containsEntry("employeeUsername", admin.username());
		assertThat(rollbacks.get(1)).containsEntry("oldValue", "READY")
				.containsEntry("newValue", "IN_PROGRESS (reason: Forgot an item)")
				.containsEntry("employeeUsername", admin.username());
		assertThat(rollbacks).allSatisfy(row -> {
			assertThat(((Number) row.get("employeeId")).longValue()).isEqualTo(admin.id());
			assertThat(row.get("timestamp")).isNotNull();
		});

		// Finish the visit: CLOSED is terminal and rejects a rollback.
		client.transition(adminBearer, id, AppointmentStatus.PAID, null).andExpect(status().isOk());
		client.transition(adminBearer, id, AppointmentStatus.CLOSED, null).andExpect(status().isOk());
		long rowsAtClosed = auditCount(id);
		for (AppointmentStatus target : new AppointmentStatus[] { AppointmentStatus.PAID, AppointmentStatus.READY,
				AppointmentStatus.IN_PROGRESS }) {
			client.transition(adminBearer, id, target, "Reopen the visit").andExpect(status().isConflict());
		}
		client.get("/api/appointments/" + id, adminBearer).andExpect(jsonPath("$.status").value("CLOSED"));
		assertThat(auditCount(id)).isEqualTo(rowsAtClosed);
		assertNoPasswordInAnyResponse();
	}

	@Test
	void removingALineItemAfterAPaymentLeavesANegativeBalanceAndRejectsFurtherPayments() throws Exception {
		startAsAdmin();
		VetAccount vetAccount = client.createVetEmployee(adminBearer, VET_PASSWORD);
		String vetBearer = client.login(vetAccount.username(), vetAccount.password());
		Household household = client.createHousehold(adminBearer);
		long serviceId = client.createService(adminBearer, "50.00");
		long id = client.book(adminBearer, household.petId(), vetAccount.id());
		client.transition(adminBearer, id, AppointmentStatus.CHECKED_IN, null).andExpect(status().isOk());
		client.transition(vetBearer, id, AppointmentStatus.IN_PROGRESS, null).andExpect(status().isOk());
		client.notes(vetBearer, id, "Cough", "Kennel cough").andExpect(status().isOk());
		ResultActions item = client.addServiceItem(vetBearer, id, serviceId, 2);
		item.andExpect(status().isCreated());
		long itemId = E2eClient.<Number>read(item, "$.lineItems[0].id").longValue();
		client.transition(vetBearer, id, AppointmentStatus.READY, null).andExpect(status().isOk());
		client.pay(adminBearer, id, "100.00").andExpect(status().isCreated());

		client.transition(adminBearer, id, AppointmentStatus.IN_PROGRESS, "Item billed twice by mistake")
				.andExpect(status().isOk());
		client.removeLineItem(vetBearer, id, itemId).andExpect(status().isOk())
				.andExpect(content().string(containsString("\"total\":0.00")))
				.andExpect(content().string(containsString("\"balance\":-100.00")));
		client.transition(vetBearer, id, AppointmentStatus.READY, null).andExpect(status().isOk());

		client.pay(adminBearer, id, "1.00").andExpect(status().isConflict());
		client.transition(adminBearer, id, AppointmentStatus.PAID, null).andExpect(status().isConflict());
		client.get("/api/appointments/" + id, adminBearer).andExpect(jsonPath("$.status").value("READY"))
				.andExpect(jsonPath("$.payments.length()").value(1))
				.andExpect(content().string(containsString("\"balance\":-100.00")));
		assertNoPasswordInAnyResponse();
	}

	/** Books, checks in, starts, bills 2 x 50.00 and marks READY, all through the API. */
	private long readyAppointmentWithATotalOf100(VetAccount vetAccount, String vetBearer, Household household)
			throws Exception {
		long serviceId = client.createService(adminBearer, "50.00");
		long id = client.book(adminBearer, household.petId(), vetAccount.id());
		client.transition(adminBearer, id, AppointmentStatus.CHECKED_IN, null).andExpect(status().isOk());
		client.transition(vetBearer, id, AppointmentStatus.IN_PROGRESS, null).andExpect(status().isOk());
		client.notes(vetBearer, id, "Limping", "Sprain").andExpect(status().isOk());
		client.addServiceItem(vetBearer, id, serviceId, 2).andExpect(status().isCreated());
		client.transition(vetBearer, id, AppointmentStatus.READY, null).andExpect(status().isOk());
		return id;
	}

	// ---- assertions -------------------------------------------------------------------------------------------

	private void assertSearchFinds(String bearer, String parameter, String value, Household household)
			throws Exception {
		client.search(bearer, parameter, value).andExpect(status().isOk())
				.andExpect(jsonPath("$.owners[?(@.owner.id == " + household.ownerId() + ")]").isNotEmpty())
				.andExpect(jsonPath("$.pets[?(@.pet.id == " + household.petId() + ")]").isNotEmpty());
	}

	private void assertCompleteRecord(ResultActions result, String root, long id) throws Exception {
		result.andExpect(jsonPath(root + ".id").value(id))
				.andExpect(jsonPath(root + ".status").value("CLOSED"))
				.andExpect(jsonPath(root + ".diagnosis").value("Sprained left hind paw"))
				.andExpect(jsonPath(root + ".anamnesis").value("Limping since Monday, no trauma seen"))
				.andExpect(jsonPath(root + ".owner.deleted").value(true))
				.andExpect(jsonPath(root + ".total").value(closeTo(130.0, 0.001)))
				.andExpect(jsonPath(root + ".balance").value(closeTo(0.0, 0.001)))
				.andExpect(jsonPath(root + ".lineItems.length()").value(2))
				.andExpect(jsonPath(root + ".prescriptions.length()").value(1))
				.andExpect(jsonPath(root + ".prescriptions[0].dosage").value("1 tablet"))
				.andExpect(jsonPath(root + ".payments.length()").value(2))
				.andExpect(jsonPath(root + ".payments[0].amount").value(closeTo(100.0, 0.001)))
				.andExpect(jsonPath(root + ".payments[1].amount").value(closeTo(30.0, 0.001)));
	}

	private void assertNoPasswordInAnyResponse() {
		assertThat(client.responseBodies()).isNotEmpty()
				.allSatisfy(body -> assertThat(body.toLowerCase()).doesNotContain("password"));
	}

	private long auditCount(long appointmentId) throws Exception {
		return client.auditRows(adminBearer, appointmentId, "").size();
	}

	// ---- helpers that perform an action and register the audit row it must have written ---------------------

	private static String totals(String total, String balance) {
		return "total=" + total + ", balance=" + balance;
	}

	private void move(Actor actor, String bearer, long id, AppointmentStatus from, AppointmentStatus to,
			String reason, String action) throws Exception {
		client.transition(bearer, id, to, reason).andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value(to.name()));
		expected.add(new ExpectedAudit(action, from.name(),
				to.name() + (reason == null ? "" : " (reason: " + reason + ")"), actor));
	}

	private void added(Actor actor, ResultActions added, String totalBefore, String totalAfter) throws Exception {
		added.andExpect(status().isCreated()).andExpect(content().string(containsString("\"total\":" + totalAfter)));
		expected.add(new ExpectedAudit("LINE_ITEM_ADDED", totals(totalBefore, totalBefore),
				totals(totalAfter, totalAfter), actor));
	}

	private void paid(long id, String amount, String balanceBefore, String balanceAfter) throws Exception {
		client.pay(adminBearer, id, amount).andExpect(status().isCreated())
				.andExpect(content().string(containsString("\"balance\":" + balanceAfter)));
		expected.add(new ExpectedAudit("PAYMENT_REGISTERED", totals("130.00", balanceBefore),
				totals("130.00", balanceAfter), admin));
	}

	/**
	 * The audit log of the appointment holds exactly one row per status change, line-item add and remove, and payment
	 * the flow performed (and none for the prescription or the clinical notes), in order, written by the acting user.
	 */
	private void assertAuditTrailMatchesTheActionsPerformed(long id) throws Exception {
		List<Map<String, Object>> rows = new ArrayList<>(client.auditRows(adminBearer, id, ""));
		Collections.reverse(rows);

		assertThat(rows).as("one audit row per audited action performed in the flow").hasSameSizeAs(expected);
		for (int i = 0; i < expected.size(); i++) {
			ExpectedAudit want = expected.get(i);
			Map<String, Object> row = rows.get(i);
			assertThat(row.get("entityType")).as("row %d entityType", i).isEqualTo("APPOINTMENT");
			assertThat(((Number) row.get("entityId")).longValue()).as("row %d entityId", i).isEqualTo(id);
			assertThat(row.get("action")).as("row %d action", i).isEqualTo(want.action());
			assertThat(row.get("oldValue")).as("row %d oldValue", i).isEqualTo(want.oldValue());
			assertThat(row.get("newValue")).as("row %d newValue", i).isEqualTo(want.newValue());
			assertThat(row.get("employeeId")).as("row %d employeeId", i).isNotNull();
			assertThat(((Number) row.get("employeeId")).longValue()).as("row %d employeeId", i)
					.isEqualTo(want.actor().id());
			assertThat(row.get("employeeUsername")).as("row %d employee", i).isEqualTo(want.actor().username());
			assertThat(row.get("timestamp")).as("row %d timestamp", i).isNotNull();
		}
		assertThat(expected).as("7 status changes, 3 adds, 1 remove, 2 payments").hasSize(13);
	}
}
