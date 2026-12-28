package org.catrobat.catroid.test.robolectric.stage;

import android.app.Application;
import android.app.Dialog;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import org.catrobat.catroid.CatroidApplication;
import org.catrobat.catroid.R;
import org.catrobat.catroid.TrustedDomainManager;
import org.catrobat.catroid.common.Constants;
import org.catrobat.catroid.content.actions.WebAction;
import org.catrobat.catroid.stage.BrickDialogManager;
import org.catrobat.catroid.stage.StageActivity;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.ParameterizedRobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class BrickDialogManagerWebAccessTest {

	@ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
	public static Collection<Object[]> links() {
		return Arrays.asList(new Object[][] {
				{"sms:123", null},
				{"mailto:user@catrobat.org", null},
				{"spotify:track:123", null},
				{"whatsapp://send?text=hello", null},
				{"whatsapp://catrobat.org/send", null},
				{"viber://chat", null},
				{"viber://catrobat.org/chat", null},
				{"ftp://www.catrobat.org/file", null},
				{"catrobat.org/path", null},
				{"https:/catrobat.org/path", null},
				{"http://", null},
				{"https://exa mple.org/", null},
				{"https://bad_host.org/", null},
				{"https://www./", null},
				{"https://www.catrobat.org/path", "catrobat.org"},
				{"http://catrobat.org:8080/path", "catrobat.org"},
				{"HTTPS://www.catrobat.org/path", "catrobat.org"}
		});
	}

	private final String url;
	private final String expectedDomain;
	private final List<Dialog> dialogs = new ArrayList<>();
	private BrickDialogManager manager;
	private StageActivity activity;
	private WebAction action;
	private Context previousContext;
	private Pattern previousUserTrust;
	private File trustFile;
	private byte[] previousFile;
	private byte[] initialFile;

	public BrickDialogManagerWebAccessTest(String url, String expectedDomain) {
		this.url = url;
		this.expectedDomain = expectedDomain;
	}

	@Before
	public void setUp() throws Exception {
		previousContext = CatroidApplication.getAppContext();
		CatroidApplication.setAppContext(RuntimeEnvironment.getApplication());
		activity = Robolectric.buildActivity(StageActivity.class).get();
		activity.setTheme(R.style.Catroid);
		manager = new BrickDialogManager(activity);
		action = new WebAction() {
			@Override public void handleResponse() { }
			@Override public void handleError(String error) { }
		};
		previousUserTrust = TrustedDomainManager.INSTANCE.getUserTrustListPattern();
		trustFile = Constants.TRUSTED_USER_DOMAINS_FILE;
		previousFile = trustFile.exists() ? Files.readAllBytes(trustFile.toPath()) : null;
		Files.createDirectories(trustFile.getParentFile().toPath());
		initialFile = "{\"domains\":[\"existing.example\"]}".getBytes(StandardCharsets.UTF_8);
		Files.write(trustFile.toPath(), initialFile);
	}

	@After
	public void tearDown() throws Exception {
		for (Dialog dialog : dialogs) {
			dialog.setOnDismissListener(null);
			dialog.dismiss();
		}
		shadowOf(Looper.getMainLooper()).idle();
		if (trustFile != null) {
			if (previousFile == null) {
				Files.deleteIfExists(trustFile.toPath());
			} else {
				Files.write(trustFile.toPath(), previousFile);
			}
		}
		TrustedDomainManager.INSTANCE.setUserTrustListPattern(previousUserTrust);
		CatroidApplication.setAppContext(previousContext);
	}

	@Test
	public void alwaysStaysVisibleInNeutralSlotAndRequiresHttpDomain() {
		AlertDialog dialog = show(webDialog());

		Button always = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);

		assertEquals(View.VISIBLE, always.getVisibility());
		assertEquals(activity.getString(R.string.always), always.getText().toString());
		assertEquals(expectedDomain != null, always.isEnabled());
		assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
		assertTrue(dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled());
		TextView request = dialog.findViewById(R.id.request_url);
		assertEquals(url, request.getText().toString());
		assertPermission(WebAction.PermissionStatus.UNKNOWN);
	}

	@Test
	public void onceButtonGrantsRequestWithoutSavingDomain() throws Exception {
		AlertDialog dialog = show(webDialog());

		click(dialog, AlertDialog.BUTTON_POSITIVE);

		assertPermission(WebAction.PermissionStatus.GRANTED);
		assertTrustUnchanged();
	}

	@Test
	public void denyButtonDeniesRequestWithoutSavingDomain() throws Exception {
		AlertDialog dialog = show(webDialog());

		click(dialog, AlertDialog.BUTTON_NEGATIVE);

		assertPermission(WebAction.PermissionStatus.DENIED);
		assertTrustUnchanged();
	}

	@Test
	public void directTrustDialogRejectsInvalidDomainAndWaitsForHttpConfirmation() throws Exception {
		AlertDialog web = webDialog();

		AlertDialog trust = trustDialog(web);

		if (expectedDomain == null) {
			assertNull(trust);
		} else {
			assertNotNull(trust);
			show(trust);
			TextView domain = trust.findViewById(R.id.request_url);
			assertEquals(expectedDomain, domain.getText().toString());
		}
		assertPermission(WebAction.PermissionStatus.UNKNOWN);
		assertTrustUnchanged();
	}

	@Test
	public void alwaysConfirmationPersistsOnlyValidHttpDomain() throws Exception {
		AlertDialog trust = trustDialog(webDialog());
		if (expectedDomain == null) {
			assertNull(trust);
			assertPermission(WebAction.PermissionStatus.UNKNOWN);
			assertTrustUnchanged();
			return;
		}
		show(trust);

		click(trust, AlertDialog.BUTTON_POSITIVE);

		assertPermission(WebAction.PermissionStatus.GRANTED);
		JSONObject saved = new JSONObject(new String(Files.readAllBytes(trustFile.toPath()), StandardCharsets.UTF_8));
		assertEquals(2, saved.getJSONArray(Constants.TRUST_LIST_JSON_ARRAY_NAME).length());
		assertEquals(expectedDomain, saved.getJSONArray(Constants.TRUST_LIST_JSON_ARRAY_NAME).getString(1));
	}

	@Test
	public void forcedAlwaysClickCannotTrustApplicationOrMalformedUri() throws Exception {
		assumeTrue(expectedDomain == null);
		AlertDialog web = show(webDialog());
		assertFalse(web.getButton(AlertDialog.BUTTON_NEUTRAL).isEnabled());
		web.getButton(AlertDialog.BUTTON_NEUTRAL).setEnabled(true);

		click(web, AlertDialog.BUTTON_NEUTRAL);

		assertPermission(WebAction.PermissionStatus.UNKNOWN);
		assertTrustUnchanged();
	}

	private AlertDialog webDialog() {
		return ReflectionHelpers.callInstanceMethod(manager, "createWebAccessDialog",
				from(WebAction.class, action), from(String.class, url));
	}

	private AlertDialog trustDialog(Dialog web) {
		return ReflectionHelpers.callInstanceMethod(manager, "createTrustDomainDialog",
				from(WebAction.class, action), from(String.class, url), from(Dialog.class, web));
	}

	private AlertDialog show(AlertDialog dialog) {
		dialog.setOnDismissListener(null);
		dialog.show();
		dialogs.add(dialog);
		shadowOf(Looper.getMainLooper()).idle();
		return dialog;
	}

	private void click(AlertDialog dialog, int button) {
		dialog.getButton(button).performClick();
		shadowOf(Looper.getMainLooper()).idle();
	}

	private void assertPermission(WebAction.PermissionStatus expected) {
		assertEquals(expected, ReflectionHelpers.getField(action, "permissionStatus"));
	}

	private void assertTrustUnchanged() throws Exception {
		assertArrayEquals(initialFile, Files.readAllBytes(trustFile.toPath()));
	}
}
