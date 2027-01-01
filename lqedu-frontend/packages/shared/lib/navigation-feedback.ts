type NavigationFeedbackPhase = "start" | "done";

const NAVIGATION_FEEDBACK_EVENT = "lqedu:navigation-feedback";

type NavigationFeedbackDetail = {
  phase: NavigationFeedbackPhase;
  reason?: string;
};

export function beginNavigationFeedback(reason?: string) {
  dispatchNavigationFeedback({ phase: "start", reason });
}

export function endNavigationFeedback(reason?: string) {
  dispatchNavigationFeedback({ phase: "done", reason });
}

export function onNavigationFeedback(listener: (detail: NavigationFeedbackDetail) => void) {
  if (typeof window === "undefined") {
    return () => {};
  }

  const handler = (event: Event) => {
    listener((event as CustomEvent<NavigationFeedbackDetail>).detail);
  };

  window.addEventListener(NAVIGATION_FEEDBACK_EVENT, handler);
  return () => window.removeEventListener(NAVIGATION_FEEDBACK_EVENT, handler);
}

function dispatchNavigationFeedback(detail: NavigationFeedbackDetail) {
  if (typeof window === "undefined") {
    return;
  }

  window.dispatchEvent(new CustomEvent(NAVIGATION_FEEDBACK_EVENT, { detail }));
}
