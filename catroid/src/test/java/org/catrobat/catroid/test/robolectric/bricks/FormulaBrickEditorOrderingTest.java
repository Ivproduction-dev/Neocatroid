package org.catrobat.catroid.test.robolectric.bricks;

import android.view.View;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.R;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.bricks.SetXBrick;
import org.catrobat.catroid.ui.SpriteActivity;
import org.catrobat.catroid.ui.recyclerview.fragment.ScriptFragment;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertSame;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class FormulaBrickEditorOrderingTest {

	@Rule
	public TemporaryFolder temporaryFolder = new TemporaryFolder();
	private ActivityController<SpriteActivity> controller;

	@After
	public void tearDown() {
		if (controller != null) {
			controller.pause().stop().destroy();
		}
		ProjectManager.getInstance().resetProjectManager();
	}

	@Test
	public void snapshotRunsOnEditorThreadBeforeEditorOpens() throws Exception {
		controller = Robolectric.buildActivity(SpriteActivity.class);
		SpriteActivity activity = controller.get();
		Project project = new Project(activity, "editor-order-test");
		project.setDirectory(temporaryFolder.newFolder());
		Sprite sprite = new Sprite("sprite");
		project.getDefaultScene().addSprite(sprite);
		ProjectManager.getInstance().setCurrentProject(project);
		ProjectManager.getInstance().setCurrentSprite(sprite);
		ProjectManager.getInstance().setCurrentlyEditedScene(project.getDefaultScene());
		controller.create().resume();
		SnapshotFragment fragment = new SnapshotFragment();
		activity.getSupportFragmentManager().beginTransaction()
				.replace(R.id.fragment_container, fragment).commitNow();
		OrderingBrick brick = new OrderingBrick(fragment);
		View view = brick.getView(activity).findViewById(R.id.brick_set_x_edit_text);

		brick.onClick(view);

		assertSame(Thread.currentThread(), brick.snapshotThreadWhenEditorOpened);
	}

	public static class SnapshotFragment extends ScriptFragment {
		private volatile Thread snapshotThread;

		@Override
		public boolean copyProjectForUndoOption() {
			snapshotThread = Thread.currentThread();
			return false;
		}
	}

	private static class OrderingBrick extends SetXBrick {
		private final SnapshotFragment fragment;
		private Thread snapshotThreadWhenEditorOpened;

		OrderingBrick(SnapshotFragment fragment) {
			this.fragment = fragment;
		}

		@Override
		public void showFormulaEditorToEditFormula(View view) {
			snapshotThreadWhenEditorOpened = fragment.snapshotThread;
		}
	}
}
